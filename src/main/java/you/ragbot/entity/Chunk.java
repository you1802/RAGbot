package you.ragbot.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Array;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "chunks")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Chunk {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private long id; // 固有のID
    private long documentId; // documentのID
    private int chunkIndex; // 分割した文書の何番目のチャンクか
    private String content; // チャンクに含まれるテキスト
    private int pageNumber; //　文書の何ページ目か

    @JdbcTypeCode(SqlTypes.VECTOR)
    @Array(length = 768)
    private float[] embedding; // テキスト埋め込み
}
