package you.ragbot.config;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;
import java.util.Objects;

import static you.ragbot.config.Constants.*;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {
    private final RequestMappingHandlerMapping handlerMapping;
    private final ObjectMapper objectMapper;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) {

        http.authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.FORWARD, DispatcherType.ERROR).permitAll() // サーバー内部で発生する転送(FORWARD),エラー処理(ERROR)はすべて許可
                        .requestMatchers(LOGIN_PAGE, CSS_PATH, JS_PATH).permitAll() // ログインページとJS、CSSは全員許可
                        .requestMatchers("/user/**").hasRole(AUTH_USER) // USER専用ページとapi
                        .requestMatchers("/admin/**").hasRole(AUTH_ADMIN) // ADMIN専用ページとapi
                        .requestMatchers("/test/**").permitAll() // テスト用あとで削除
                        .anyRequest().denyAll()) //残りは全部拒否

                // ------ ログイン関係の設定 ------
                .formLogin(login -> login
                        .loginPage(LOGIN_PAGE) // ログインページ
                        .loginProcessingUrl(LOGIN_PATH) // ログイン用APIのパスを設定

                        // -------- ログイン成功時 --------
                        .successHandler((_, response, authentication) -> {
                            boolean isAdmin = authentication.getAuthorities().stream() // ADMIN権限を持っているかチェック
                                    .anyMatch(auth -> Objects.equals(auth.getAuthority(), "ROLE_" + AUTH_ADMIN));

                            response.setStatus(HttpServletResponse.SC_OK); // ステータスコードを200に
                            response.setContentType("application/json"); // コンテンツタイプをJSONに
                            if (isAdmin) { //ADMINかどうかをクライアントに伝えるためのJSONを書き込む
                                objectMapper.writeValue(response.getWriter(), Map.of(
                                        "code", 200,
                                        "auth", "admin"
                                ));
                            } else {
                                objectMapper.writeValue(response.getWriter(), Map.of(
                                        "code", 200,
                                        "auth", "user"
                                ));
                            }
                        })

                        // ------- ログイン失敗時 -------
                        .failureHandler((_, response, _) -> {
                            response.setStatus(HttpServletResponse.SC_OK);// ステータスコードを200に
                            response.setContentType("application/json");// コンテンツタイプをJSONに
                            objectMapper.writeValue(response.getWriter(), Map.of( //ログイン失敗時はcode=401を返す
                                    "code", 401
                            ));
                        })
                )

                .logout(logout -> logout
                        .logoutUrl(LOGOUT_PATH)
                        .logoutSuccessUrl(LOGIN_PAGE)
                )

                // ------ 例外処理 -------
                .exceptionHandling(exception -> exception
                        .authenticationEntryPoint((request, response, _) -> {
                            boolean isPageExists = false; // アクセスしようとしたページかapiが存在するかのフラグ

                            try {
                                if (handlerMapping.getHandler(request) != null) { // リクエストされたURLがマッピングリストに存在するかのチェック
                                    isPageExists = true; // 存在する場合はフラグをtrueに
                                }
                            } catch (Exception _) {} // 例外時は存在しないものとして扱う

                            if (isPageExists) {
                                response.sendError(HttpServletResponse.SC_FORBIDDEN); // フラグがtrueの時は403
                            } else {
                                response.sendError(HttpServletResponse.SC_NOT_FOUND); // falseの時は404
                            }
                                }));
        return http.build();
    }

    // パスワードエンコーダー
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}