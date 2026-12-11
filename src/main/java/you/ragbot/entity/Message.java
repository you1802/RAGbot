package you.ragbot.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.List;

@Entity
@Table(name = "messages")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Message {
    /** メッセージ成功か失敗かのステータス */
    public enum Status {
        COMPLETED,
        INTERRUPTED,
        FAILED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private long id; // id
    private String role; // user、assistantのどちらか
    private String content; // 内容
    private LocalDateTime createdAt; // 作成日時

    @Enumerated(EnumType.STRING) // statusは文字列でDBに保存する
    private Status status; // ステータス

    @ManyToOne
    @JoinColumn(name = "conversation_id", nullable = false)
    private Conversation conversation; // このメッセージが含まれる会話

    @OneToMany(mappedBy = "message")
    private List<MessageSource> sources; // このメッセージの根拠
}
