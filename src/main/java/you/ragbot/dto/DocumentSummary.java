package you.ragbot.dto;

import java.time.LocalDateTime;

public record DocumentSummary(Long id, String filename, String status, LocalDateTime createdAt) {}
