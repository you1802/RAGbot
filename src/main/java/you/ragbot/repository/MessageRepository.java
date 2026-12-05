package you.ragbot.repository;


import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import you.ragbot.entity.Message;

import java.util.List;

@Repository
public interface MessageRepository extends JpaRepository<Message, Long> {
    /** AIに送る会話履歴取得、新しい順にリミット件数まで取得 */
    List<Message> findByConversationIdOrderByCreatedAtDesc(Long conversationId, Limit limit);

    /** 会話履歴取得用、根拠を含めた古い順に全権取得 */
    @EntityGraph(attributePaths = "messages")
    List<Message> findAllByConversationIdOrderByCreatedAtAsc(Long conversationId);
}