package you.ragbot.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import you.ragbot.entity.Chunk;

@Repository
public interface ChunkRepository extends JpaRepository<Chunk, Long> {
    /**
     * ドキュメントidを指定してチャンクを削除
     */
    void deleteByDocumentId(long id);
}
