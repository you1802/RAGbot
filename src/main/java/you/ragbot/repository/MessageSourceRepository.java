package you.ragbot.repository;

import you.ragbot.entity.MessageSource;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface MessageSourceRepository extends JpaRepository<MessageSource, Long> {
}
