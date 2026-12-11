package you.ragbot.dto;

import java.util.List;

/** Sseで送信する情報用のシールインターフェース */
public sealed interface SsePayload {
    /** メタ情報、IDを一度だけ先に送る */
    record Meta(Long conversationId) implements SsePayload {}

    /** 通常のメッセージのストリーミング用 */
    record Message(String text) implements SsePayload{}

    /** エラーの時一度だけ送られる */
    record Error(String code, String message, List<Evidence> evidences, String messageStatus) implements SsePayload{}

    /** 正常終了時に一度だけ送られる */
    record Done(List<Evidence> evidences, String messageStatus) implements SsePayload{}
}
