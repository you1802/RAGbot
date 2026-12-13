package you.ragbot.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Limit;
import you.ragbot.entity.Chunk;
import you.ragbot.entity.Conversation;
import you.ragbot.entity.Message;
import you.ragbot.entity.MessageSource;
import you.ragbot.entity.User;
import you.ragbot.repository.ConversationRepository;
import you.ragbot.repository.MessageRepository;
import you.ragbot.repository.MessageSourceRepository;
import you.ragbot.repository.UserRepository;
import you.ragbot.security.CustomUserDetails;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** ChatService.ask()の単体テスト。全てモックのため、Flash/埋め込みのRPDは消費しない。DBも不要。 */
class ChatServiceTest {

    private ConversationRepository conversationRepository;
    private MessageRepository messageRepository;
    private MessageSourceRepository messageSourceRepository;
    private UserRepository userRepository;
    private RagService ragService;
    private ChatService chatService;
    private MessagePersistenceService messagePersistenceService;

    private CustomUserDetails principal;
    private User userEntity;
    private Conversation conversation;
    private Chunk chunk;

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

        userEntity = mock(User.class);
        when(userEntity.getId()).thenReturn(1L);
        principal = mock(CustomUserDetails.class);
        when(principal.user()).thenReturn(userEntity);

        conversation = mock(Conversation.class);
        when(conversation.getId()).thenReturn(10L);

        chunk = mock(Chunk.class);

        when(conversationRepository.save(any(Conversation.class))).thenReturn(conversation);
        when(userRepository.getReferenceById(1L)).thenReturn(userEntity);
        when(messageRepository.save(any(Message.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(messageRepository.findByConversationIdOrderByCreatedAtDesc(eq(10L), any(Limit.class)))
                .thenReturn(new ArrayList<>());
    }

    private RagService.Answer answerWithSource() {
        return new RagService.Answer("9時00分〜18時00分です。",
                List.of(new RagService.Retrieved(chunk, 0.9, "test-manual.pdf")));
    }

    @Test
    void ask_newConversation_returnsNewId_andSavesQuestionAnswerAndSources() {
        when(ragService.answer(anyString(), anyList(), any())).thenReturn(answerWithSource());

        ChatService.ChatResult result = chatService.ask(principal, null, "所定労働時間は？");

        // 新規会話のIDが戻ること（2往復目に同じ会話へ続けられる前提）
        assertEquals(10L, result.conversationId());
        assertEquals("9時00分〜18時00分です。", result.answer().answer());

        // 質問と回答の2件が保存されること（回答未保存の回帰防止）
        ArgumentCaptor<Message> saved = ArgumentCaptor.forClass(Message.class);
        verify(messageRepository, times(2)).save(saved.capture());
        assertEquals("user", saved.getAllValues().get(0).getRole());
        assertEquals("所定労働時間は？", saved.getAllValues().get(0).getContent());
        assertEquals("assistant", saved.getAllValues().get(1).getRole());
        assertEquals("9時00分〜18時00分です。", saved.getAllValues().get(1).getContent());

        // 根拠が similarity 付きで保存されること
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<MessageSource>> sources = ArgumentCaptor.forClass(List.class);
        verify(messageSourceRepository).saveAll(sources.capture());
        assertEquals(1, sources.getValue().size());
        assertEquals(0.9, sources.getValue().get(0).getSimilarity(), 1e-9);
    }

    /** 新規会話では履歴が空のため、lastQuery は null で渡ること。 */
    @Test
    void ask_newConversation_passesNullLastQuery() {
        when(ragService.answer(anyString(), anyList(), any())).thenReturn(answerWithSource());

        chatService.ask(principal, null, "所定労働時間は？");

        verify(ragService).answer(eq("所定労働時間は？"), eq(List.of()), isNull());
    }

    @Test
    void ask_existingConversation_returnsSameId() {
        when(conversationRepository.findByIdAndUserId(10L, 1L)).thenReturn(Optional.of(conversation));
        when(ragService.answer(anyString(), anyList(), any())).thenReturn(answerWithSource());

        ChatService.ChatResult result = chatService.ask(principal, 10L, "それは何時までですか");

        assertEquals(10L, result.conversationId());
        verify(conversationRepository, never()).save(any(Conversation.class));
    }

    @Test
    void ask_otherUsersConversation_throws_andDoesNotCallRag() {
        when(conversationRepository.findByIdAndUserId(99L, 1L)).thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class,
                () -> chatService.ask(principal, 99L, "質問"));

        verify(ragService, never()).answer(anyString(), anyList(), any());
        verify(messageRepository, never()).save(any(Message.class));
    }

    /**
     * 回帰テスト: 履歴が古い順で、ユーザー発言の本文が落ちないこと。
     * あわせて、直前のユーザー質問が lastQuery として渡ること。
     */
    @Test
    void ask_historyIsChronological_andKeepsUserContent() {
        when(conversationRepository.findByIdAndUserId(10L, 1L)).thenReturn(Optional.of(conversation));

        Message olderUser = mock(Message.class);
        when(olderUser.getRole()).thenReturn("user");
        when(olderUser.getContent()).thenReturn("前の質問");
        Message newerAssistant = mock(Message.class);
        when(newerAssistant.getRole()).thenReturn("assistant");
        when(newerAssistant.getContent()).thenReturn("前の回答");
        when(messageRepository.findByConversationIdOrderByCreatedAtDesc(eq(10L), any(Limit.class)))
                .thenReturn(new ArrayList<>(List.of(newerAssistant, olderUser)));
        when(ragService.answer(anyString(), anyList(), any())).thenReturn(answerWithSource());

        chatService.ask(principal, 10L, "次の質問");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<String>> history = ArgumentCaptor.forClass(List.class);
        // lastQuery は直前のユーザー質問（検索クエリ連結用）
        verify(ragService).answer(eq("次の質問"), history.capture(), eq("前の質問"));
        assertEquals(List.of("ユーザー: 前の質問", "アシスタント: 前の回答"), history.getValue());
    }

    /** 根拠なし（該当なし回答）でも回答が履歴に残ること。 */
    @Test
    void ask_noRetrieved_stillSavesAnswer() {
        when(ragService.answer(anyString(), anyList(), any()))
                .thenReturn(new RagService.Answer("資料に該当する情報がありません。", List.of()));

        ChatService.ChatResult result = chatService.ask(principal, null, "おすすめのラーメン屋は？");

        assertEquals(10L, result.conversationId());
        ArgumentCaptor<Message> saved = ArgumentCaptor.forClass(Message.class);
        verify(messageRepository, times(2)).save(saved.capture());
        assertEquals("資料に該当する情報がありません。", saved.getAllValues().get(1).getContent());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<MessageSource>> sources = ArgumentCaptor.forClass(List.class);
        verify(messageSourceRepository).saveAll(sources.capture());
        assertTrue(sources.getValue().isEmpty());
    }

    /** 汎用エラーメッセージでも、質問だけが残らず、エラー文が回答として保存されること。 */
    @Test
    void ask_genericErrorAnswer_savesQuestionAndErrorPair() {
        when(ragService.answer(anyString(), anyList(), any()))
                .thenReturn(new RagService.Answer(
                        "回答の生成に失敗しました。時間をおいて再度お試しください。", List.of()));

        chatService.ask(principal, null, "質問");

        ArgumentCaptor<Message> saved = ArgumentCaptor.forClass(Message.class);
        verify(messageRepository, times(2)).save(saved.capture());
        assertEquals("user", saved.getAllValues().get(0).getRole());
        assertEquals("assistant", saved.getAllValues().get(1).getRole());
    }
}
