package you.ragbot.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import reactor.core.publisher.Sinks;
import you.ragbot.dto.*;
import you.ragbot.exception.MessageSaveFailException;
import you.ragbot.security.CustomUserDetails;
import you.ragbot.service.ChatService;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import static you.ragbot.config.Constants.*;

/** チャット関係のAPIコントローラー */
@RestController
@RequiredArgsConstructor
public class ChatApiController {
    private final ChatService chatService;

    // ------- user専用 --------

    /** 質問と会話IDを受け取り、結果を返す。 */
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

    @PostMapping(value = CHAT_STREAM_PATH, produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamChat(@AuthenticationPrincipal CustomUserDetails user,
                                 @RequestParam(value = "conversationId", required = false) Long conversationId,
                                 @RequestParam("query") String query) {
        SseEmitter emitter = new SseEmitter(120_000L); // タイムアウト１２０秒のSseEmitterを作成

        AtomicBoolean completed = new AtomicBoolean(false); // エミッターの多重終了を防ぐためのフラグ
        Runnable completeOnce = () -> { //エミッター通常終了
            if(completed.compareAndSet(false, true)) {
                emitter.complete();
            }
        };

        Consumer<Throwable> completeOnceWithError = throwable -> { // エミッターエラー終了
            if(completed.compareAndSet(false, true)) {
                emitter.completeWithError(throwable);
            }
        };

        ChatService.StreamResult streamResult = chatService.streamAsk(user, conversationId, query);

        // 開始時にメタ情報を送る。会話IDと参考元資料情報
        try {
            sendEvent(emitter, new SsePayload.Meta(streamResult.conversationId()));
        } catch (IOException | IllegalStateException e) {
            completeOnceWithError.accept(e);
            streamResult.flux().subscribe().dispose();
            return emitter;
        }

        Sinks.One<Void> disconnectSignal = Sinks.one(); // 切断やタイムアウト、エラーを通知するための中断スイッチ

        // emitterのすべての終了イベントを中断スイッチに紐づけ
        emitter.onCompletion(disconnectSignal::tryEmitEmpty);
        emitter.onTimeout(() -> {
            disconnectSignal.tryEmitEmpty();
            completeOnce.run();
        });
        emitter.onError(e -> {
            disconnectSignal.tryEmitEmpty();
            completeOnceWithError.accept(e);
        });

        streamResult.flux()
                .takeUntilOther(disconnectSignal.asMono())
                .subscribe(
                        event -> {
                            try {
                                sendEvent(emitter, toPayload(event));
                            } catch (IOException | IllegalStateException e) {
                                completeOnceWithError.accept(e);
                                disconnectSignal.tryEmitEmpty();
                            }
                        },
                        error -> {
                            // ここに来るのは保存失敗など、イベント化していない失敗だけ
                            SsePayload.Error payload = error instanceof MessageSaveFailException
                                    ? new SsePayload.Error("save_error",
                                    error.getMessage(), List.of(), null)
                                    : new SsePayload.Error("streaming_error",
                                    GENERIC_ERROR_MESSAGE, List.of(), null);
                            try {
                                sendEvent(emitter, payload);
                                completeOnce.run();
                            } catch (IOException | IllegalStateException e) {
                                completeOnceWithError.accept(e);
                            } finally {
                                disconnectSignal.tryEmitEmpty();
                            }
                        },
                        () -> {
                            completeOnce.run();
                            disconnectSignal.tryEmitEmpty();
                        });
        return emitter;
    }

    private SsePayload toPayload(ChatService.ChatStreamEvent event) {
        return switch (event) {
            case ChatService.ChatStreamEvent.MessageStream m ->
                    new SsePayload.Message(m.text());
            case ChatService.ChatStreamEvent.Done d ->
                    new SsePayload.Done(d.evidences(), d.status().toString());
            case ChatService.ChatStreamEvent.Error e ->
                    new SsePayload.Error(e.code(), e.message(), e.evidences(), e.status().toString());
        };
    }

    /** SsePayloadの型を判別し、内容をストリーミングする共通メソッド。 */
    private void sendEvent(SseEmitter emitter, SsePayload payload) throws IOException {
        String eventName = switch (payload) { // シールインターフェースなのでdefault文は不要
            case SsePayload.Meta _ -> "meta";
            case SsePayload.Message _ -> "message";
            case SsePayload.Done _ ->  "done";
            case SsePayload.Error _ -> "error";
        };
            emitter.send(SseEmitter.event()
                    .name(eventName)
                    .data(payload));
    }

    /** ユーザーごとの会話リストを返す */
    @GetMapping(CONVERSATIONS_PATH)
    public List<ConversationSummary> getConversations(@AuthenticationPrincipal CustomUserDetails user) {
        return chatService.getConversationSummary(user);
    }

    /** 会話IDを受け取って会話履歴を返す */
    @GetMapping(CONVERSATION_MESSAGE_PATH)
    public List<ChatHistory> getChatHistory(@AuthenticationPrincipal CustomUserDetails user, @RequestParam("conversationId") long conversationId) {
        return chatService.getChatHistory(user, conversationId);
    }

    /** 会話IDを受け取ってその会話内容を削除する */
    @DeleteMapping(DELETE_CONVERSATION_PATH)
    public Map<String, Object> deleteConversation(@AuthenticationPrincipal CustomUserDetails user, @RequestParam("conversationId") long conversationId) {
        return chatService.deleteConversation(user, conversationId);
    }
}
