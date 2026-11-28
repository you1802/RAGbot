package you.ragbot.config;

import org.apache.tika.Tika;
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
}
