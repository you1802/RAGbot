package you.ragbot.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import you.ragbot.entity.Document;

@Repository
public interface DocumentRepository extends JpaRepository<Document,Long> {
}
