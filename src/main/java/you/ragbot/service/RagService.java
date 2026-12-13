package you.ragbot.service;

import com.google.genai.errors.ApiException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import you.ragbot.entity.Chunk;
import you.ragbot.exception.RelatedChunkNotFoundException;
import you.ragbot.repository.ChunkRepository;

import java.util.List;
import java.util.function.Supplier;

import static you.ragbot.config.Constants.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class RagService {
    private final ChatClient chatClient;

    private final ChunkRepository chunkRepository;
    private final EmbeddingService embeddingService;

    /** チャンク検索結果(チャンク、コサイン類似度) */
    public record Retrieved(Chunk chunk, double similarity, String filename) {}
    /** 質問応答の結果 */
    public record Answer(String answer, List<Retrieved> retrieved) {}

    /** ストリーミング用のFluxサプライヤーと根拠のリスト */
    public record StreamAnswer(Supplier<Flux<String>> fluxSupplier, List<Retrieved> retrieved) {}

    /** 質問からベクターを生成して、DBに関連チャンク問い合わせをし、関連チャンクがあればストリーミング用サプライヤーと根拠を組み立てて返す */
    public StreamAnswer streamAnswer(String query, List<String> historyTurns, String lastQuery) throws RelatedChunkNotFoundException {
        String embQuery = lastQuery == null ? query : lastQuery + " " + query; //　前回の質問がある場合は前回の質問を結合してベクター取得用にする

        float[] queryVector = embeddingService.embedQuery(embQuery); // 質問のベクターを取得
        List<Retrieved> retrievedList = searchChunks(queryVector); // DBから関係するチャンクを検索

        if (retrievedList.isEmpty()) { // 関連チャンクがない場合は、AIに問い合わせをせずに例外を投げて下流でハンドリングする
            throw new RelatedChunkNotFoundException("関連チャンクがありません。");
        }

        String userPrompt = generateUserPrompt(query, retrievedList, historyTurns); // 送るプロンプトを生成する
        Supplier<Flux<String>> fluxSupplier = () -> // 必要な時まで処理を遅延させるためにsupplierでラップ
                chatClient.prompt()
                        .system(SYSTEM_PROMPT)
                        .user(userPrompt)
                        .stream().content();

        return new StreamAnswer(fluxSupplier, retrievedList);
    }

    /** データーベースから関連チャンクを検索するペルパー */
    private List<Retrieved> searchChunks(float[] queryVector) {
        double maxDistance = 1.0 - SIMILARITY_THRESHOLD; // コサイン類似度をコサイン距離に変換。
        SearchResults<Chunk> results = chunkRepository.searchByEmbeddingNear( // DBから質問に関係あるチャンクを検索する
                Vector.of(queryVector), // 質問のベクトル
                Score.of(maxDistance, ScoringFunction.cosine()), // 距離の閾値、距離関数をコサイン距離に指定
                Limit.of(TOP_K)); // 上位何件取得するか

        return results.stream() // 結果をRetrievedにしてリストにして返す
                .map(result -> new Retrieved(result.getContent(), 1 - result.getScore().getValue(), result.getContent().getDocument().getFilename()))
                .toList();
    }

    /** 実際にAIに質問を送って結果を返す */
    private String sendPrompt(String prompt) {
        try {
            return chatClient.prompt()
                    .system(SYSTEM_PROMPT)
                    .user(prompt)
                    .call()
                    .content();
        } catch (RuntimeException e) {
            if (isRateLimited(e)) { // エラーが429ならユーザーにその旨を伝える
                log.warn("chat rate limit", e);
                return RATE_LIMIT_MESSAGE;
            }
            log.warn("send prompt error", e);
            return GENERIC_ERROR_MESSAGE;
        }
    }

    /** 429かどうかのチェック */
    private boolean isRateLimited(Throwable e) {
        if (e instanceof ApiException apiException) {
            return apiException.code() == 429;
        }
        String msg = String.valueOf(e.getMessage());
        return msg.contains("RESOURCE_EXHAUSTED");
    }

    /** プロンプトを生成するヘルパー */
    private String generateUserPrompt(String query, List<Retrieved> retrievedList, List<String> historyTurns) {
        StringBuilder context = new StringBuilder();
        retrievedList.forEach(r ->
                context.append("[文書: ").append(r.filename())
                .append(" / ページ: ").append(r.chunk().getPageNumber()).append("]\n")
                .append(r.chunk().getContent()).append("\n\n"));

        StringBuilder history = new StringBuilder();
        historyTurns.forEach(h -> history.append(h).append("\n"));

        return """
                # コンテキスト
                %s
                # これまでの会話
                %s
                # 質問
                %s
                """.formatted(context, history, query);
    }

    /** 質問と質問履歴と前回の質問から答えを生成する。非ストリーミング */
    public Answer answer(String query, List<String> historyTurns, String lastQuery) {
        String embQuery = lastQuery == null ? query : lastQuery + " " + query; //　前回の質問がある場合は前回の質問を結合してベクター取得用にする

        float[] queryVector = embeddingService.embedQuery(embQuery); // 質問のベクターを取得
        List<Retrieved> retrievedList = searchChunks(queryVector); // DBから関係するチャンクを検索
        if (retrievedList.isEmpty()) {
            return new Answer(NO_MATCH_MESSAGE, retrievedList); // 検索結果が空の場合はジェミニを呼ばずに結果を返す
        }
        String userPrompt = generateUserPrompt(query, retrievedList, historyTurns); // 送るプロンプトを生成する

        String text = sendPrompt(userPrompt);
        if (RATE_LIMIT_MESSAGE.equals(text) || GENERIC_ERROR_MESSAGE.equals(text)) { // 返答がエラーメッセージの場合
            return new Answer(text, List.of()); // エラーメッセージと空のリストを返す
        }
        return new Answer(text, retrievedList); // AIの返答と根拠のチャンクを返す
    }
}