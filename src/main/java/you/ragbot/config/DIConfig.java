package you.ragbot.config;

import com.google.genai.Client;
import com.google.genai.types.HttpOptions;
import com.google.genai.types.HttpRetryOptions;
import org.apache.tika.Tika;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * シングルトン登録用コンフィグ
 */
@Configuration
public class DIConfig {
    /** MIME特定用 */
    @Bean
    public Tika tika() {
        return new Tika();
    }

    /** リトライなしにしたクライアント。自動的にGoogleGenAiTextEmbeddingModelに注入される */
    @Bean
    public Client googleGeminiClient() {
        HttpRetryOptions noRetry = HttpRetryOptions.builder()
                .attempts(1) //リトライ回数を０に設定
                .build();
        HttpOptions httpOptions = HttpOptions.builder().retryOptions(noRetry).build();

        return Client.builder()
                .httpOptions(httpOptions)
                .build();
    }

    /** Gemini用チャットクライアント */
    @Bean
    public ChatClient chatClient(ChatClient.Builder chatClientBuilder) {
        return chatClientBuilder.build();
    }
}