package you.ragbot.repository;

import jakarta.transaction.Transactional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import you.ragbot.entity.Conversation;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface ConversationRepository extends JpaRepository<Conversation, Long> {
    Optional<Conversation> findByIdAndUserId(Long conversationId, Long userId);

    List<Conversation> findAllByUserIdOrderByUpdatedAtDesc(Long userId);

    boolean existsByIdAndUserId(Long conversationId, Long userId);

    @Transactional
    @Modifying
    @Query("UPDATE Conversation c SET c.updatedAt = :now WHERE c.id = :id")
    void updateUpdatedAt(@Param("id") Long id, @Param("now") LocalDateTime now);
}