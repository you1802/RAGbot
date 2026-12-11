package you.ragbot.dto;

import you.ragbot.entity.Message;

import java.util.List;

/**
 * チャット履歴取得用レコード
 * @param role ユーザーまたはアシスタントどちらのチャットか
 * @param content 内容
 * @param evidences 根拠
 */
public record ChatHistory(String role, String content, List<Evidence> evidences, Message.Status status) {}
