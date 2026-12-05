package you.ragbot.dto;

import java.time.LocalDateTime;

/**
 * 会話一覧取得のレスポンス用レコード
 * @param conversationId 会話ID
 * @param title タイトル
 * @param updatedAt 最終更新日時
 */
public record ConversationSummary(long conversationId, String title, LocalDateTime updatedAt) {}
