package you.ragbot.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import you.ragbot.dto.UploadResult;
import you.ragbot.security.CustomUserDetails;
import you.ragbot.service.DocumentService;

import java.util.List;

import static you.ragbot.config.Constants.UPLOAD_DOCUMENT_PATH;

@RestController
@RequiredArgsConstructor
public class ApiController {
    private final DocumentService documentService;

    // -------- ADMIN専用API ---------
    @PostMapping(UPLOAD_DOCUMENT_PATH)
    public List<UploadResult> uploadDocument(@RequestParam("files") List<MultipartFile> files, @AuthenticationPrincipal CustomUserDetails user) {
        return documentService.uploadDocuments(files, user.getUsername());
    }
}
