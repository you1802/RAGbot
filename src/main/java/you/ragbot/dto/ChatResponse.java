package you.ragbot.dto;

import java.util.List;

/**
 * チャットの回答のレスポンス用レコード
 * @param conversationId 会話ID
 * @param evidences 根拠のリスト
 * @param answer 回答
 */
public record ChatResponse(Long conversationId, List<Evidence> evidences, String answer) {}
