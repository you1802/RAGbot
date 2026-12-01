package you.ragbot.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * アップロードしたドキュメントの情報用エンティティ
 */
@Entity
@Table(name = "documents")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Document {
    /**
     * 文書取り込み処理の進行状況
     */
    public enum Status {
        PENDING, // 受付済み、待機中
        PROCESSING, // 処理中
        COMPLETED, // 取り込み正常終了
        FAILED // 取り込み失敗
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private long id; // 固有のID
    private String filename; // ファイル名
    private long fileSize; // ファイルサイズ
    private String uploadedBy; // アップロードしたユーザー名
    private LocalDateTime createdAt; // アップロード日時

    @Enumerated(EnumType.STRING) // statusは文字列でDBに保存する
    private Status status;
}