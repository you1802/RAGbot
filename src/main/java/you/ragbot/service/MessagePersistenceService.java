package you.ragbot.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import you.ragbot.entity.Conversation;
import you.ragbot.entity.Message;
import you.ragbot.entity.MessageSource;
import you.ragbot.repository.ConversationRepository;
import you.ragbot.repository.MessageRepository;
import you.ragbot.repository.MessageSourceRepository;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class MessagePersistenceService {
    private final ConversationRepository conversationRepository;
    private final MessageRepository messageRepository;
    private final MessageSourceRepository messageSourceRepository;

    /** トランザクション処理でAI側の回答と根拠を保存し、会話の更新日時を更新する */
    @Transactional
    public void saveAssistantMessage(Long conversationId,
                                     String text,
                                     List<RagService.Retrieved> retrieved,
                                     Message.Status status) {
        Conversation conversationRef = conversationRepository.getReferenceById(conversationId);
        Message assistantMessage = messageRepository.save(Message.builder()
                .conversation(conversationRef)
                .content(text)
                .role("assistant")
                .status(status)
                .createdAt(LocalDateTime.now())
                .build());

        List<MessageSource> messageSources = new ArrayList<>();
        for (RagService.Retrieved ret : retrieved) {
            messageSources.add(MessageSource.builder()
                    .message(assistantMessage)
                    .chunk(ret.chunk())
                    .similarity(ret.similarity())
                    .build());
        }
        messageSourceRepository.saveAll(messageSources);
        conversationRepository.updateUpdatedAt(conversationId, LocalDateTime.now());
    }
}
