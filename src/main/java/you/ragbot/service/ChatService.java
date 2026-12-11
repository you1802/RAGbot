package you.ragbot.service;

import com.google.genai.errors.ApiException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import you.ragbot.dto.ChatHistory;
import you.ragbot.dto.ConversationSummary;
import you.ragbot.dto.Evidence;
import you.ragbot.entity.Chunk;
import you.ragbot.entity.Conversation;
import you.ragbot.entity.Message;
import you.ragbot.entity.MessageSource;
import you.ragbot.exception.MessageSaveFailException;
import you.ragbot.exception.RelatedChunkNotFoundException;
import you.ragbot.repository.ConversationRepository;
import you.ragbot.repository.MessageRepository;
import you.ragbot.repository.MessageSourceRepository;
import you.ragbot.repository.UserRepository;
import you.ragbot.security.CustomUserDetails;
import you.ragbot.security.annotation.IsUser;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

import static you.ragbot.config.Constants.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class ChatService {
    private final ConversationRepository conversationRepository;
    private final MessageRepository messageRepository;
    private final MessageSourceRepository messageSourceRepository;
    private final UserRepository userRepository;
    private final RagService ragService;
    private final MessagePersistenceService messagePersistenceService;

    /** 答えと根拠にに会話IDを追加したレコード */
    public record ChatResult(Long conversationId, RagService.Answer answer) {}

    public record StreamResult(Long conversationId, Flux<ChatStreamEvent> flux) {}

    public sealed interface ChatStreamEvent {
        record MessageStream(String text) implements ChatStreamEvent {}
        record Done(Message.Status status, List<Evidence> evidences) implements ChatStreamEvent {}
        record Error(String code, String message, Message.Status status, List<Evidence> evidences) implements ChatStreamEvent {}
    }

    /** 会話履歴に最後の質問を追加したレコード */
    public record RecentHistory(List<String > history, String lastQuery) {}

    @IsUser
    public ChatResult ask(CustomUserDetails user, @Nullable Long conversationId, String query) {
        long userId = user.user().getId();
        Optional<Long> conversationIdOpt = Optional.ofNullable(conversationId); // 会話idをオプショナルでラップ

        Conversation conversation = conversationIdOpt.map(id -> // 会話idがNULLでない場合はDBから会話を取得
                        conversationRepository.findByIdAndUserId(id, userId)
                                .orElseThrow(() -> new IllegalArgumentException("会話が見つかりません。")))
                .orElseGet(() -> // NULLの場合は新規会話扱いとする
                        conversationRepository.save(Conversation.builder() // リポジトリに新規会話を保存しつつ取得
                                .title(query.length() > 50 ? query.substring(0, 50) + "…" : query)
                                .user(userRepository.getReferenceById(userId))
                                .createdAt(LocalDateTime.now())
                                .build()));

        long cid = conversation.getId(); // 会話IDを取得
        RecentHistory history = recentHistory(cid); // 必要な会話の履歴を取得

        messageRepository.save(Message.builder() // 質問をリポジトリに保存
                .conversation(conversation)
                .content(query)
                .role("user")
                .createdAt(LocalDateTime.now())
                .build());

        RagService.Answer answer = ragService.answer(query, history.history(), history.lastQuery); // 質問の答えを取得

        Message assistantMessage = messageRepository.save(Message.builder() // 質問の答えを保存
                .conversation(conversation)
                .content(answer.answer())
                .role("assistant")
                .createdAt(LocalDateTime.now())
                .build());

        List<MessageSource> messageSources = new ArrayList<>();
        for (RagService.Retrieved retrieved : answer.retrieved()) { // 質問の答えの根拠のチャンクリストを作成
            messageSources.add(MessageSource.builder()
                    .message(assistantMessage)
                    .chunk(retrieved.chunk())
                    .similarity(retrieved.similarity())
                    .build());
        }
        messageSourceRepository.saveAll(messageSources); // 根拠を保存
        conversationRepository.updateUpdatedAt(cid, LocalDateTime.now()); // 会話の更新日時を更新
        return new ChatResult(cid, answer);
    }

    public StreamResult streamAsk(CustomUserDetails user, @Nullable Long conversationId, String query) {
        long userId = user.user().getId();
        Optional<Long> conversationIdOpt = Optional.ofNullable(conversationId); // 会話idをオプショナルでラップ

        Conversation conversation = conversationIdOpt.map(id -> // 会話idがNULLでない場合はDBから会話を取得
                        conversationRepository.findByIdAndUserId(id, userId)
                                .orElseThrow(() -> new IllegalArgumentException("会話が見つかりません。")))
                .orElseGet(() -> // NULLの場合は新規会話扱いとする
                        conversationRepository.save(Conversation.builder() // リポジトリに新規会話を保存しつつ取得
                                .title(query.length() > 50 ? query.substring(0, 50) + "…" : query)
                                .user(userRepository.getReferenceById(userId))
                                .createdAt(LocalDateTime.now())
                                .build()));

        long cid = conversation.getId(); // 会話IDを取得
        RecentHistory history = recentHistory(cid); // 必要な会話の履歴を取得

        messageRepository.save(Message.builder() // 質問をリポジトリに保存
                .conversation(conversation)
                .content(query)
                .role("user")
                .status(Message.Status.COMPLETED) // ユーザーのメッセージは常にCOMPLETED
                .createdAt(LocalDateTime.now())
                .build());

        RagService.StreamAnswer streamAnswer;
        try {
            streamAnswer = ragService.streamAnswer(query, history.history(), history.lastQuery);
        } catch (RelatedChunkNotFoundException e) { // 質問の内容が資料にない場合
            messageRepository.save(Message.builder() // DBに該当する資料がないことを保存する。
                    .conversation(conversation)
                    .content(NO_MATCH_MESSAGE)
                    .role("assistant")
                    .status(Message.Status.COMPLETED)
                    .createdAt(LocalDateTime.now())
                    .build());
            conversationRepository.updateUpdatedAt(cid, LocalDateTime.now()); // 更新時間のアップデート
            return new StreamResult(cid, Flux.just(
                    new ChatStreamEvent.MessageStream(NO_MATCH_MESSAGE),
                    new ChatStreamEvent.Done(Message.Status.COMPLETED, List.of())) // 結果に会話IDとメッセージとステータスを返す。
            );
        } catch (RuntimeException e) { // embeddingの429などの,その他の例外
            String msg = isRateLimited(e) ? RATE_LIMIT_MESSAGE : GENERIC_ERROR_MESSAGE;
            messageRepository.save(Message.builder()
                    .conversation(conversation)
                    .content(msg)
                    .role("assistant")
                    .status(Message.Status.FAILED)
                    .createdAt(LocalDateTime.now())
                    .build());
            conversationRepository.updateUpdatedAt(cid, LocalDateTime.now());
            return new StreamResult(cid, Flux.just(
                    new ChatStreamEvent.Error("stream_error", msg, Message.Status.FAILED, List.of())) // メッセージとステータスとコードを返す
            );
        }

        List<Evidence> evidences = new ArrayList<>(); // ユーザーに提示する根拠のリスト
        streamAnswer.retrieved().forEach(retrieved ->
                evidences.add(new Evidence(
                        retrieved.filename(),
                        retrieved.chunk().getPageNumber(),
                        retrieved.chunk().getContent(),
                        retrieved.similarity()
                )));

        Flux<ChatStreamEvent> flux = Flux.defer(() -> {
            StringBuilder responseBuffer = new StringBuilder(); // DB保存とメッセージを受け取ったかの判定用
            AtomicBoolean isSaved = new AtomicBoolean(false); // DBへの多重保存を防止するためのアトミックブーリアン

            Flux<ChatStreamEvent> messages = streamAnswer.fluxSupplier().get()
                    .filter(text -> !text.isEmpty())
                    .doOnNext(responseBuffer::append) // AIから流れてきた文章が空でないならバッファーに追加
                    .map(ChatStreamEvent.MessageStream::new); // チャットストリームイベントに変換して流す

            Mono<ChatStreamEvent> terminal = Mono.defer(() -> responseBuffer.isEmpty()
                    ? saveAssistantMessageMono(cid, GENERIC_ERROR_MESSAGE, List.of(), Message.Status.FAILED, isSaved)
                      .thenReturn(new ChatStreamEvent.Error("stream_error", GENERIC_ERROR_MESSAGE, Message.Status.FAILED, List.of()))
                    : saveAssistantMessageMono(cid, responseBuffer.toString(), streamAnswer.retrieved(), Message.Status.COMPLETED, isSaved)
                      .thenReturn(new ChatStreamEvent.Done(Message.Status.COMPLETED, evidences)
            ));

            return messages.concatWith(terminal)
                    .onErrorResume(e -> {
                            if (e instanceof MessageSaveFailException) { // 保存失敗エラーは下流に流す
                                return Flux.error(e);
                            }

                            boolean isResponseEmpty = responseBuffer.isEmpty();
                            String baseErrorMsg = isRateLimited(e) ? RATE_LIMIT_MESSAGE : GENERIC_ERROR_MESSAGE;

                            if (isResponseEmpty) {
                                return saveAssistantMessageMono(cid, baseErrorMsg, List.of(), Message.Status.FAILED, isSaved)
                                        .thenReturn(new ChatStreamEvent.Error("stream_error", baseErrorMsg, Message.Status.FAILED, List.of()));
                            } else {
                                String interruptedMsg = "…\n" + baseErrorMsg;
                                return saveAssistantMessageMono(cid, responseBuffer + interruptedMsg, streamAnswer.retrieved(), Message.Status.INTERRUPTED, isSaved)
                                        .thenReturn(new ChatStreamEvent.Error("stream_error", interruptedMsg, Message.Status.INTERRUPTED, evidences));
                            }
                    })

                    .doOnCancel(() -> {
                        String snapshot = responseBuffer.toString();
                        boolean isResponseEmpty = snapshot.isEmpty();
                        String text = isResponseEmpty ? STREAMING_CANCEL_MESSAGE : responseBuffer + "…\n" + STREAMING_CANCEL_MESSAGE;
                        List<RagService.Retrieved> evidenceList = isResponseEmpty ? List.of() : streamAnswer.retrieved();

                        saveAssistantMessageMono(cid, text, evidenceList, Message.Status.INTERRUPTED, isSaved)
                                .subscribe(_ -> {}, e -> log.error("キャンセル時の保存に失敗しました", e));
                    });
        });
        return new StreamResult(cid, flux);
    }

    /** ストリーミング終了時のDB保存を別のスレッドに逃すためのメソッド。終了通知とエラー通知とトランザクション処理も行う */
    private Mono<Void> saveAssistantMessageMono(Long conversationId, String text, List<RagService.Retrieved> retrieved, Message.Status status, AtomicBoolean isSaved) {
        return Mono.fromCallable(() -> {
            try {
                if (!isSaved.compareAndSet(false, true)) { // 同じメッセージと根拠を保存しないように排他制御する
                    return null;
                }
                messagePersistenceService.saveAssistantMessage(conversationId, text, retrieved, status);
                return null;
            } catch (Exception e) {
                log.error("assistantメッセージの保存に失敗しました conversationId={} status={}", conversationId, status, e);
                throw new MessageSaveFailException(MESSAGE_SAVE_FAIL_MESSAGE, e);
            }
        }).subscribeOn(Schedulers.boundedElastic()).then();
    }

    /** ストリーミング終了時のDB保存を別のスレッドに逃すためのメソッド */
    private void saveAssistantMessage(Long conversationId, String text, List<RagService.Retrieved> retrieved, Message.Status status, AtomicBoolean isSaved) {
        if (!isSaved.compareAndSet(false, true)) return; // 同じメッセージと根拠を保存しないように排他制御する
        Schedulers.boundedElastic().schedule(() -> {
            Conversation conversationRef = conversationRepository.getReferenceById(conversationId); // Conversationのプロキシを取得
            Message assistantMessage = messageRepository.save(Message.builder() // メッセージをDBに保存
                    .conversation(conversationRef)
                    .content(text)
                    .role("assistant")
                    .status(status)
                    .createdAt(LocalDateTime.now())
                    .build());
            List<MessageSource> messageSources = new ArrayList<>();
            for (RagService.Retrieved ret : retrieved) { // 質問の答えの根拠のチャンクリストを作成
                messageSources.add(MessageSource.builder()
                        .message(assistantMessage)
                        .chunk(ret.chunk())
                        .similarity(ret.similarity())
                        .build());
            }
            messageSourceRepository.saveAll(messageSources); // 根拠を保存
            conversationRepository.updateUpdatedAt(conversationId, LocalDateTime.now()); // 会話の更新日時を更新
        });
    }

    /** 429かどうかのチェック */
    private boolean isRateLimited(Throwable e) {
        if (e instanceof ApiException apiException) {
            return apiException.code() == 429;
        }
        String msg = String.valueOf(e.getMessage());
        return msg.contains("RESOURCE_EXHAUSTED");
    }

    /** メッセージを必要な情報が入ったリストに変換するヘルパー */
    private RecentHistory recentHistory(Long conversationId) {
        int maxMessages = HISTORY_TURNS * 2; // 最大いくつのメッセージを次の質問時に入れるか

        List<Message> recent = messageRepository.findByConversationIdOrderByCreatedAtDesc(conversationId, Limit.of(maxMessages)); // 最新のメッセージを0~最大数まで取得
        Collections.reverse(recent); // 履歴を古い順に並び変え

        List<String> turns = new ArrayList<>();

        recent.forEach(message -> turns.add( // メッセージがユーザーのものか、アシスタントのものかの表記と文章ををListに
                (message.getRole().equals("user") ? "ユーザー" : "アシスタント")
                        + ": "
                        + message.getContent()));

        String lastQuery = recent.reversed().stream() // 前回の質問を取得
                .filter(message -> message.getRole().equals("user")).findFirst()
                .map(Message::getContent).orElse(null);

        return new RecentHistory(turns, lastQuery);
    }

    /** ユーザーの会話一覧を取得する */
    @IsUser
    public List<ConversationSummary> getConversationSummary(CustomUserDetails user) {
        List<Conversation> conversations = conversationRepository.findAllByUserIdOrderByUpdatedAtDesc(user.user().getId());
        List<ConversationSummary> conversationSummaries = new ArrayList<>();
        conversations.forEach(conversation ->
                conversationSummaries.add(new ConversationSummary(
                conversation.getId(),
                conversation.getTitle(),
                conversation.getUpdatedAt()
        )));
        return conversationSummaries;
    }

    /** 自身の会話なら会話IDから会話履歴を返す */
    @IsUser
    public List<ChatHistory> getChatHistory(CustomUserDetails user, Long conversationId) {
        if (!conversationRepository.existsByIdAndUserId(conversationId, user.user().getId())) { // 会話が存在してユーザー自身のものかチェック
            throw new IllegalArgumentException("会話が存在しません。");
        }

        List<Message> messages = messageRepository.findAllByConversationIdOrderByCreatedAtAsc(conversationId); // 古い順にメッセージ履歴を取得
        List<ChatHistory> chatHistories = new ArrayList<>();
        messages.forEach(message -> {
            List<Evidence> evidences = new ArrayList<>();
            message.getSources().forEach(source -> {
                Chunk chunk = source.getChunk();
                evidences.add(new Evidence(
                        chunk.getDocument().getFilename(),
                        chunk.getPageNumber(),
                        chunk.getContent(),
                        source.getSimilarity()
                ));
            });
            chatHistories.add(new ChatHistory(
                    message.getRole(),
                    message.getContent(),
                    evidences,
                    message.getStatus()
                    ));
        });
        return chatHistories;
    }

    /** 会話IDを受け取って、自身の会話ならその会話を削除する */
    @IsUser
    public Map<String, Object> deleteConversation(CustomUserDetails user, long conversationId) {
        if (!conversationRepository.existsByIdAndUserId(conversationId, user.user().getId())) { // 会話が存在してユーザー自身のものかチェック
            throw new IllegalArgumentException("会話が存在しません。");
        }
        try {
            conversationRepository.deleteById(conversationId);
        } catch (Exception e) {
            log.warn("database error: {}", e.getMessage());
            throw new IllegalStateException("削除に失敗しました。データベース関連エラーです。");
        }
        return Map.of("code", 200,
                "message", "削除に成功しました。");
    }
}