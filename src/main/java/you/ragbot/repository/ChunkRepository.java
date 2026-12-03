package you.ragbot.repository;

import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Score;
import org.springframework.data.domain.SearchResults;
import org.springframework.data.domain.Vector;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import you.ragbot.entity.Chunk;

@Repository
public interface ChunkRepository extends JpaRepository<Chunk, Long> {
    /** ドキュメントidを指定してチャンクを削除 */
    void deleteByDocumentId(long id);

    /** 意味の近さがScoreの閾値以内のものを,上位Limit件まで取得する */
    SearchResults<Chunk> searchByEmbeddingNear(Vector vector, Score score, Limit limit);
}
