package you.ragbot.service;

import com.google.genai.errors.ApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.google.genai.text.GoogleGenAiTextEmbeddingOptions;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import static you.ragbot.config.Constants.*;

/** テキスト埋め込みを担当するクラス */
@Service
@RequiredArgsConstructor
public class EmbeddingService {
    private final EmbeddingModel embeddingModel;

    private int previosCount = 0; // 前回行ったテキスト埋め込みの件数

    /** 質問側のテキスト埋め込みオプション */
    private final GoogleGenAiTextEmbeddingOptions queryOptions = GoogleGenAiTextEmbeddingOptions.builder()
            .model("gemini-embedding-001")
            .taskType(GoogleGenAiTextEmbeddingOptions.TaskType.RETRIEVAL_QUERY)
            .dimensions(768)
            .build();

    /** 質問を受け取ってテキスト埋め込みする */
    public float[] embedQuery(String query) {
        float[] vector = executeEmbedWithRetry(() ->
                embeddingModel.call(new EmbeddingRequest(List.of(query), queryOptions))
                        .getResults().getFirst().getOutput());
        if (vector.length != DIMENSIONS) {
            throw new IllegalStateException("埋め込みの次元数が不正です");
        }
        return vector;
    }

    /** 文書側のテキストリストすべてに対してテキスト埋め込みを行う */
    public synchronized List<float[]> embedAll(List<String> texts) {
        List<float[]> results = new ArrayList<>(texts.size());
        for (int i = 0; i < texts.size(); i += GROUP_SIZE) {
            pase(); // 無料枠の制限にかからないように待つ
            int count = Math.min(texts.size(), i + GROUP_SIZE); // 今回行う件数
            List<String> group = texts.subList(i, count); // 今回行う件数分文章を抽出
            List<float[]> vectors = executeEmbedWithRetry(() -> embeddingModel.embed(group));
            if (vectors.size() != group.size() // 次元数チェック
                    || vectors.stream().anyMatch(v -> v.length != DIMENSIONS)) {
                throw new IllegalStateException("埋め込みの次元数が不正です");
            }
            results.addAll(vectors); // 結果をリストに入れる
            previosCount = group.size(); // 次のループの時待つときに使う変数
        }
        return results;
    }

    /** リトライ回数分だけリトライする(テキスト埋め込み用) */
    private <T> T executeEmbedWithRetry(Supplier<T> action) {
        long waitMs = 10_000;
        for (int attempt = 0; ; attempt++) {
            try {
                return action.get();
            } catch (RuntimeException e) {
                if (attempt >= MAX_RETRIES || !isRateLimited(e)) throw e;
                sleep(waitMs);
                waitMs *= 2;
            }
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

    /** 無料枠の制限にかからないように時間を空ける */
    private void pase() {
        sleep(previosCount * 2000L);
    }

    /** 処理をミリ秒停止させる */
    private void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
