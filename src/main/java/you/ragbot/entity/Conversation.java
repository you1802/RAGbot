package you.ragbot.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "conversations")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Conversation {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private long id; // 会話id
    private String title; // タイトル
    private LocalDateTime createdAt; // 作成日時
    private LocalDateTime updatedAt; // 更新日時

    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    private User user; // どのユーザーの会話か
}
