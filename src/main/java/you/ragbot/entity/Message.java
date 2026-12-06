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
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private long id; // id
    private String role; // user、assistantのどちらか
    private String content; // 内容
    private LocalDateTime createdAt; // 作成日時

    @ManyToOne
    @JoinColumn(name = "conversation_id", nullable = false)
    private Conversation conversation; // このメッセージが含まれる会話

    @OneToMany(mappedBy = "message")
    private List<MessageSource> sources;
}
