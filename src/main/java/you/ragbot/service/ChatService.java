package you.ragbot.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import you.ragbot.dto.ChatHistory;
import you.ragbot.dto.ConversationSummary;
import you.ragbot.dto.Evidence;
import you.ragbot.entity.Chunk;
import you.ragbot.entity.Conversation;
import you.ragbot.entity.Message;
import you.ragbot.entity.MessageSource;
import you.ragbot.repository.ConversationRepository;
import you.ragbot.repository.MessageRepository;
import you.ragbot.repository.MessageSourceRepository;
import you.ragbot.repository.UserRepository;
import you.ragbot.security.CustomUserDetails;
import you.ragbot.security.annotation.IsUser;

import java.time.LocalDateTime;
import java.util.*;

import static you.ragbot.config.Constants.HISTORY_TURNS;

@Service
@RequiredArgsConstructor
@Slf4j
public class ChatService {
    private final ConversationRepository conversationRepository;
    private final MessageRepository messageRepository;
    private final MessageSourceRepository messageSourceRepository;
    private final UserRepository userRepository;
    private final RagService ragService;

    /** 答えと根拠にに会話IDを追加したレコード */
    public record ChatResult(Long conversationId, RagService.Answer answer) {}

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
                    evidences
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