package you.ragbot.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Limit;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;
import you.ragbot.entity.Chunk;
import you.ragbot.entity.Conversation;
import you.ragbot.entity.Message;
import you.ragbot.entity.User;
import you.ragbot.exception.RelatedChunkNotFoundException;
import you.ragbot.repository.ConversationRepository;
import you.ragbot.repository.MessageRepository;
import you.ragbot.repository.MessageSourceRepository;
import you.ragbot.repository.UserRepository;
import you.ragbot.security.CustomUserDetails;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** ChatService.streamAsk()の単体テスト。全てモックのためGeminiのRPDは消費しない。DBも不要。 */
class ChatServiceStreamTest {

    private ConversationRepository conversationRepository;
    private MessageRepository messageRepository;
    private MessageSourceRepository messageSourceRepository;
    private UserRepository userRepository;
    private RagService ragService;
    private MessagePersistenceService messagePersistenceService;
    private ChatService chatService;

    private CustomUserDetails principal;
    private List<RagService.Retrieved> retrieved;

    @BeforeEach
    void setUp() {
        conversationRepository = mock(ConversationRepository.class);
        messageRepository = mock(MessageRepository.class);
        messageSourceRepository = mock(MessageSourceRepository.class);
        userRepository = mock(UserRepository.class);
        ragService = mock(RagService.class);
        messagePersistenceService = mock(MessagePersistenceService.class);
        chatService = new ChatService(conversationRepository, messageRepository,
                messageSourceRepository, userRepository, ragService, messagePersistenceService);

        User userEntity = mock(User.class);
        when(userEntity.getId()).thenReturn(1L);
        principal = mock(CustomUserDetails.class);
        when(principal.user()).thenReturn(userEntity);

        Conversation conversation = mock(Conversation.class);
        when(conversation.getId()).thenReturn(10L);
        when(conversationRepository.findByIdAndUserId(10L, 1L)).thenReturn(Optional.of(conversation));
        when(messageRepository.save(any(Message.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(messageRepository.findByConversationIdOrderByCreatedAtDesc(eq(10L), any(Limit.class)))
                .thenReturn(new ArrayList<>());

        Chunk chunk = mock(Chunk.class);
        when(chunk.getPageNumber()).thenReturn(2);
        when(chunk.getContent()).thenReturn("所定労働時間は9時00分から18時00分までとする。");
        retrieved = List.of(new RagService.Retrieved(chunk, 0.9, "test-manual.pdf"));
    }

    /** イベント列を集めて、完了／エラーまで待つための入れ物。 */
    private static class Collector {
        final List<ChatService.ChatStreamEvent> events = new CopyOnWriteArrayList<>();
        final AtomicReference<Throwable> error = new AtomicReference<>();
        final CountDownLatch terminated = new CountDownLatch(1);
        Disposable disposable;

        Collector subscribe(Flux<ChatService.ChatStreamEvent> flux) {
            disposable = flux.subscribe(events::add,
                    e -> {
                        error.set(e);
                        terminated.countDown();
                    },
                    terminated::countDown);
            return this;
        }

        Collector awaitTermination() throws InterruptedException {
            if (!terminated.await(5, TimeUnit.SECONDS)) {
                fail("ストリームが 5 秒以内に終了しませんでした。events=" + events);
            }
            return this;
        }

        List<String> texts() {
            return events.stream()
                    .filter(ChatService.ChatStreamEvent.MessageStream.class::isInstance)
                    .map(e -> ((ChatService.ChatStreamEvent.MessageStream) e).text())
                    .toList();
        }

        ChatService.ChatStreamEvent last() {
            return events.get(events.size() - 1);
        }
    }

    private void stubStream(Flux<String> flux) {
        when(ragService.streamAnswer(anyString(), anyList(), any()))
                .thenReturn(new RagService.StreamAnswer(() -> flux, retrieved));
    }

    /** 保存呼び出しの引数を捕まえる。保存は非同期のため timeout 付きで待つ。 */
    private SavedCapture verifySavedOnce() {
        ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<RagService.Retrieved>> sources = ArgumentCaptor.forClass(List.class);
        ArgumentCaptor<Message.Status> status = ArgumentCaptor.forClass(Message.Status.class);
        verify(messagePersistenceService, timeout(2000).times(1))
                .saveAssistantMessage(eq(10L), text.capture(), sources.capture(), status.capture());
        return new SavedCapture(text.getValue(), sources.getValue(), status.getValue());
    }

    private record SavedCapture(String text, List<RagService.Retrieved> retrieved, Message.Status status) {
    }

    @Test
    void streamAsk_normalCompletion_emitsMessagesThenDone_andSavesCompleted() throws Exception {
        stubStream(Flux.just("こん", "にちは", ""));

        Collector c = new Collector()
                .subscribe(chatService.streamAsk(principal, 10L, "質問").flux())
                .awaitTermination();

        assertEquals(List.of("こん", "にちは"), c.texts()); // 空チャンクは流れない
        ChatService.ChatStreamEvent.Done done =
                (ChatService.ChatStreamEvent.Done) c.last();
        assertEquals(Message.Status.COMPLETED, done.status());
        assertEquals(1, done.evidences().size());

        SavedCapture saved = verifySavedOnce();
        assertEquals("こんにちは", saved.text());
        assertEquals(Message.Status.COMPLETED, saved.status());
        assertEquals(retrieved, saved.retrieved());
    }

    @Test
    void streamAsk_zeroTokens_emitsErrorFailed_andSavesWithoutSources() throws Exception {
        stubStream(Flux.empty());

        Collector c = new Collector()
                .subscribe(chatService.streamAsk(principal, 10L, "質問").flux())
                .awaitTermination();

        ChatService.ChatStreamEvent.Error error =
                (ChatService.ChatStreamEvent.Error) c.last();
        assertEquals(Message.Status.FAILED, error.status());
        assertTrue(error.evidences().isEmpty());

        SavedCapture saved = verifySavedOnce();
        assertEquals(Message.Status.FAILED, saved.status());
        assertTrue(saved.retrieved().isEmpty());
        assertEquals(error.message(), saved.text()); // 画面と DB で同じ文言
    }

    /** 回帰: 部分文エラー時に、画面だけでなく DB にも部分文が残ること。 */
    @Test
    void streamAsk_errorAfterPartialText_savesPartialTextAsInterrupted() throws Exception {
        stubStream(Flux.concat(Flux.just("途中まで"), Flux.error(new RuntimeException("boom"))));

        Collector c = new Collector()
                .subscribe(chatService.streamAsk(principal, 10L, "質問").flux())
                .awaitTermination();

        assertEquals(List.of("途中まで"), c.texts());
        ChatService.ChatStreamEvent.Error error =
                (ChatService.ChatStreamEvent.Error) c.last();
        assertEquals(Message.Status.INTERRUPTED, error.status());
        assertEquals(1, error.evidences().size());

        SavedCapture saved = verifySavedOnce();
        assertTrue(saved.text().startsWith("途中まで…\n"),
                "部分文が保存文の先頭にありません: " + saved.text());
        assertEquals(Message.Status.INTERRUPTED, saved.status());
        assertEquals(retrieved, saved.retrieved());
    }

    @Test
    void streamAsk_errorBeforeAnyText_savesFailedWithoutSources() throws Exception {
        stubStream(Flux.error(new RuntimeException("boom")));

        Collector c = new Collector()
                .subscribe(chatService.streamAsk(principal, 10L, "質問").flux())
                .awaitTermination();

        ChatService.ChatStreamEvent.Error error =
                (ChatService.ChatStreamEvent.Error) c.last();
        assertEquals(Message.Status.FAILED, error.status());
        assertTrue(error.evidences().isEmpty());

        SavedCapture saved = verifySavedOnce();
        assertEquals(Message.Status.FAILED, saved.status());
        assertTrue(saved.retrieved().isEmpty());
    }

    /** 回帰: cancel 時に保存が実際に実行されること（購読忘れの再発防止）。 */
    @Test
    void streamAsk_cancelMidStream_savesPartialTextAsInterrupted() throws Exception {
        Sinks.Many<String> sink = Sinks.many().unicast().onBackpressureBuffer();
        stubStream(sink.asFlux());

        Collector c = new Collector()
                .subscribe(chatService.streamAsk(principal, 10L, "質問").flux());
        sink.tryEmitNext("途中まで");

        // 部分文が届いてから切断する
        long deadline = System.currentTimeMillis() + 5000;
        while (c.texts().isEmpty() && System.currentTimeMillis() < deadline) {
            Thread.sleep(10);
        }
        assertEquals(List.of("途中まで"), c.texts());
        c.disposable.dispose();

        SavedCapture saved = verifySavedOnce();
        assertTrue(saved.text().startsWith("途中まで…\n"),
                "部分文が保存文の先頭にありません: " + saved.text());
        assertEquals(Message.Status.INTERRUPTED, saved.status());
        assertEquals(retrieved, saved.retrieved());
    }

    @Test
    void streamAsk_noMatch_emitsMessageThenDone_andUpdatesUpdatedAt() throws Exception {
        when(ragService.streamAnswer(anyString(), anyList(), any()))
                .thenThrow(new RelatedChunkNotFoundException(""));

        Collector c = new Collector()
                .subscribe(chatService.streamAsk(principal, 10L, "質問").flux())
                .awaitTermination();

        assertEquals(1, c.texts().size());
        ChatService.ChatStreamEvent.Done done =
                (ChatService.ChatStreamEvent.Done) c.last();
        assertEquals(Message.Status.COMPLETED, done.status());
        assertTrue(done.evidences().isEmpty());

        // 質問と no-match 回答の対が保存され、updatedAt も進むこと
        verify(messageRepository, timeout(2000).times(2)).save(any(Message.class));
        verify(conversationRepository).updateUpdatedAt(eq(10L), any(LocalDateTime.class));
        verify(messagePersistenceService, never())
                .saveAssistantMessage(any(), anyString(), anyList(), any());
    }

    /** 保存失敗は AI エラーの Error イベントに化けず、例外として下流へ流れること。 */
    @Test
    void streamAsk_saveFailure_propagatesAsSaveFailException() throws Exception {
        stubStream(Flux.just("回答"));
        doThrow(new RuntimeException("db down"))
                .when(messagePersistenceService)
                .saveAssistantMessage(any(), anyString(), anyList(), any());

        Collector c = new Collector()
                .subscribe(chatService.streamAsk(principal, 10L, "質問").flux())
                .awaitTermination();

        assertEquals(List.of("回答"), c.texts());
        assertEquals("MessageSaveFailException",
                c.error.get().getClass().getSimpleName());
    }

    /**
     * 完了が決まった後（保存実行中）に切断されても、保存は 1 回だけ COMPLETED で終わり、
     * cancel 経路の INTERRUPTED 保存に割り込まれないこと。
     */
    @Test
    void streamAsk_disconnectAfterCompletionDecision_savesCompletedExactlyOnce() throws Exception {
        stubStream(Flux.just("全文です"));
        CountDownLatch saveStarted = new CountDownLatch(1);
        CountDownLatch releaseSave = new CountDownLatch(1);
        doAnswer(invocation -> {
            saveStarted.countDown();
            releaseSave.await(5, TimeUnit.SECONDS);
            return null;
        }).when(messagePersistenceService)
                .saveAssistantMessage(any(), anyString(), anyList(), any());

        Collector c = new Collector()
                .subscribe(chatService.streamAsk(principal, 10L, "質問").flux());

        assertTrue(saveStarted.await(5, TimeUnit.SECONDS), "保存が始まりませんでした");
        c.disposable.dispose(); // 保存中に切断
        releaseSave.countDown();

        SavedCapture saved = verifySavedOnce();
        assertEquals("全文です", saved.text());
        assertEquals(Message.Status.COMPLETED, saved.status());

        // cancel 経路の保存が後から割り込んでいないこと
        Thread.sleep(300);
        verify(messagePersistenceService, org.mockito.Mockito.times(1))
                .saveAssistantMessage(any(), anyString(), anyList(), any());
    }
}
