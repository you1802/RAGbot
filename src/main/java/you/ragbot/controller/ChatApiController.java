package you.ragbot.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import you.ragbot.dto.ConversationSummary;
import you.ragbot.dto.Evidence;
import you.ragbot.dto.ChatResponse;
import you.ragbot.security.CustomUserDetails;
import you.ragbot.service.ChatService;

import java.util.ArrayList;
import java.util.List;

import static you.ragbot.config.Constants.CHAT_PATH;
import static you.ragbot.config.Constants.CONVERSIONS_PATH;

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
    @GetMapping(CONVERSIONS_PATH)
    public List<ConversationSummary> getConversations(@AuthenticationPrincipal CustomUserDetails user) {
        return chatService.getConversationSummary(user);
    }
}
