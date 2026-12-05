package you.ragbot.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import you.ragbot.dto.ChatHistory;
import you.ragbot.dto.ConversationSummary;
import you.ragbot.dto.Evidence;
import you.ragbot.dto.ChatResponse;
import you.ragbot.security.CustomUserDetails;
import you.ragbot.service.ChatService;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static you.ragbot.config.Constants.*;

/** チャット関係のAPIコントローラー */
@RestController
@RequiredArgsConstructor
public class ChatApiController {
    private final ChatService chatService;

    // ------- user専用 --------

    /**
     * 質問と会話IDを受け取り、結果を返す。
     * @param user ユーザーディティール
     * @param conversationId 会話ID
     * @param query 質問
     * @return 結果
     */
    @PostMapping(CHAT_PATH)
    public ChatResponse chat(@AuthenticationPrincipal CustomUserDetails user,
                             @RequestParam(value = "conversationId", required = false) Long conversationId,
                             @RequestParam("query") String query) {
        ChatService.ChatResult result = chatService.ask(user, conversationId, query);

        List<Evidence> evidences = new ArrayList<>(); // 根拠のリスト
        result.answer().retrieved().forEach(retrieved ->
                evidences.add(new Evidence(
                        retrieved.filename(),
                        retrieved.chunk().getPageNumber(),
                        retrieved.chunk().getContent(),
                        retrieved.similarity()
                )));
        return new ChatResponse(result.conversationId(),
                evidences,
                result.answer().answer()
                );
    }

    /**
     * ユーザーごとの会話リストを返す
     * @param user ユーザーディティール
     * @return 会話リスト
     */
    @GetMapping(CONVERSATIONS_PATH)
    public List<ConversationSummary> getConversations(@AuthenticationPrincipal CustomUserDetails user) {
        return chatService.getConversationSummary(user);
    }

    /**
     * 会話IDを受け取って会話履歴を返す
     * @param user ユーザーディティール
     * @param conversationId 会話ID
     * @return 会話履歴
     */
    @GetMapping(CONVERSATION_MESSAGE_PATH)
    public List<ChatHistory> getChatHistory(@AuthenticationPrincipal CustomUserDetails user, @RequestParam("conversationId") long conversationId) {
        return chatService.getChatHistory(user, conversationId);
    }

    /**
     * 会話IDを受け取ってその会話内容を削除する
     * @param user ユーザーディティール
     * @param conversationId 会話ID
     * @return 結果のJSON
     */
    @DeleteMapping(DELETE_CONVERSATION_PATH)
    public Map<String, Object> deleteConversation(@AuthenticationPrincipal CustomUserDetails user, @RequestParam("conversationId") long conversationId) {
        return chatService.deleteConversation(user, conversationId);
    }
}
