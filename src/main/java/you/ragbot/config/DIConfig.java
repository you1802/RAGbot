package you.ragbot.config;

import com.google.genai.Client;
import com.google.genai.types.HttpOptions;
import com.google.genai.types.HttpRetryOptions;
import org.apache.tika.Tika;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.google.genai.embedding.GoogleGenAiEmbeddingConnectionDetails;
import org.springframework.ai.model.google.genai.autoconfigure.chat.GoogleGenAiConnectionProperties;
import org.springframework.ai.model.google.genai.autoconfigure.embedding.GoogleGenAiEmbeddingConnectionProperties;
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

    /** リトライなしにしたクライアント。 */
    @Bean
    public Client googleGeminiClient(GoogleGenAiConnectionProperties properties) {
        HttpRetryOptions noRetry = HttpRetryOptions.builder()
                .attempts(1) //リトライ回数を０に設定
                .build();
        HttpOptions noRetryHttpOptions = HttpOptions.builder().retryOptions(noRetry).build();

        return Client.builder()
                .apiKey(properties.getApiKey())
                .httpOptions(noRetryHttpOptions)
                .build();
    }

    /** Gemini用チャットクライアント */
    @Bean
    public ChatClient chatClient(ChatClient.Builder chatClientBuilder) {
        return chatClientBuilder.build();
    }

    /** テキスト埋め込み用接続設定 */
    @Bean
    public GoogleGenAiEmbeddingConnectionDetails googleGenAiEmbeddingConnectionDetails(Client client, GoogleGenAiEmbeddingConnectionProperties properties) {
        return GoogleGenAiEmbeddingConnectionDetails.builder()
                .apiKey(properties.getApiKey())
                .genAiClient(client)
                .build();
    }
}