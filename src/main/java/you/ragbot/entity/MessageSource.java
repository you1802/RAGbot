package you.ragbot.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "message_sources")
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class MessageSource {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private long id;
    private double similarity; // コサイン類似度(1-距離)で保存する

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "message_id", nullable = false)
    private Message message;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "chunk_id", nullable = false)
    private Chunk chunk;
}
