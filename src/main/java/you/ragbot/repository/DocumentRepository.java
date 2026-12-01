package you.ragbot.repository;

import jakarta.transaction.Transactional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import you.ragbot.entity.Document;
import you.ragbot.entity.projection.DocumentStatusProjection;

import java.util.Optional;

@Repository
public interface DocumentRepository extends JpaRepository<Document,Long> {
    /**
     * idを指定してドキュメントのステータスを更新する
     * @param id id
     * @param status ステータス
     */
    @Transactional
    @Modifying(clearAutomatically = true)
    @Query("UPDATE Document d SET d.status = :status WHERE d.id = :id")
    void updateStatusById(@Param("id") long id, @Param("status") Document.Status status);

    <T>Optional<T> findById(@Param("id") long id, Class<T> type);
}