package you.ragbot.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "documents")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Document {
    public enum Status { // 文書取り込み処理の進行状況
        PENDING, // 受付済み、待機中
        PROCESSING, // 処理中
        COMPLETED, // 取り込み正常終了
        FAILED // 取り込み失敗
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private long id;
    private String filename;
    private long fileSize;
    private String uploadedBy;
    private LocalDateTime createdAt;

    @Enumerated(EnumType.STRING) // statusは文字列でDBに保存する
    private Status status;
}
