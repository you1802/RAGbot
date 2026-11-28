package you.ragbot.dto;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class UploadResult {
    private String filename;
    private boolean success;
    private String message;
}
