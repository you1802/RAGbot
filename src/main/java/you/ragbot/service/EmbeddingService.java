package you.ragbot.service;

import lombok.RequiredArgsConstructor;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

import static you.ragbot.config.Constants.*;

@Service
@RequiredArgsConstructor
public class EmbeddingService {
    private final EmbeddingModel embeddingModel;

    private int previosCount = 0; // 前回行ったテキスト埋め込みの件数

    /**
     * テキストリストすべてに対してテキスト埋め込みを行う
     */
    public synchronized List<float[]> embedAll(List<String> texts) {
        List<float[]> results = new ArrayList<>(texts.size());
        for (int i = 0; i < texts.size(); i += GROUP_SIZE) {
            pase();
            int count = Math.min(texts.size(), i + GROUP_SIZE); // 今回行う件数
            List<String> group = texts.subList(i, count);
            results.addAll(embedWithRetry(group));
            previosCount = group.size();
        }
        return results;
    }

    /** リトライ回数までリトライをするテキスト埋め込み用メソッド */
    private List<float[]> embedWithRetry(List<String> group) {
        long waitMs = 10_000;
        for (int attempt = 0; ; attempt++) {
            try {
                List<float[]> vectors = embeddingModel.embed(group);
                if (vectors.size() != group.size()
                        || vectors.stream().anyMatch(v -> v.length != DIMENSIONS)) {
                    throw new IllegalStateException("埋め込みの次元数が不正です");
                }
                return vectors;
            } catch (RuntimeException e) {
                if (attempt >= MAX_RETRIES || !isRateLimited(e)) throw e;
                sleep(waitMs);
                waitMs *= 2;
            }
        }
    }

    /**  */
    private boolean isRateLimited(Throwable e) {
        String msg = String.valueOf(e.getMessage());
        return msg.contains("429") || msg.contains("RESOURCE_EXHAUSTED");
    }

    private void pase() {
        sleep(previosCount * 2000L);
    }

    private void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
