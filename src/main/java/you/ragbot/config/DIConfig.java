package you.ragbot.config;

import com.google.genai.Client;
import com.google.genai.types.HttpOptions;
import com.google.genai.types.HttpRetryOptions;
import org.apache.tika.Tika;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * シングルトン登録用コンフィグ
 */
@Configuration
public class DIConfig {
    //MIMEチェック用
    @Bean
    public Tika tika() {
        return new Tika();
    }

    /** リトライなしにしたクライアント。自動的にGoogleGenAiTextEmbeddingModelに注入される */
    @Bean
    public Client googleGeminiClient(@Value("{spring.ai.google.genai.api-key}") String apikey) {
        HttpRetryOptions noRetry = HttpRetryOptions.builder()
                .attempts(1)
                .build();
        HttpOptions httpOptions = HttpOptions.builder().retryOptions(noRetry).build();

        return Client.builder()
                .apiKey(apikey)
                .httpOptions(httpOptions)
                .build();
    }
}
