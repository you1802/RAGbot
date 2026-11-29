package you.ragbot.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * ユーザーアカウントのエンティティ
 */
@Entity
@Table(name = "users")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class User {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private long id; // 固有ID
    private String username; // ユーザー名
    private String passwordHash; // ハッシュ化したパスワード
    private String role; // 権限
    private LocalDateTime createdAt; // 作成日時
}