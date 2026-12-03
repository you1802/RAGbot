package you.ragbot.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import you.ragbot.entity.Message;

@Repository
public interface MessageRepository extends JpaRepository<Message, Long> {
}
