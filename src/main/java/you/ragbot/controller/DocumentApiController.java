package you.ragbot.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import you.ragbot.dto.DocumentSummary;
import you.ragbot.dto.UploadResult;
import you.ragbot.security.CustomUserDetails;
import you.ragbot.service.DocumentService;

import java.util.List;
import java.util.Map;

import static you.ragbot.config.Constants.*;

/** 文書関係のAPIコントローラー */
@RestController
@RequiredArgsConstructor
public class DocumentApiController {
    private final DocumentService documentService;

    // -------- ADMIN専用API ---------

    /** 文書アップロード用API */
    @PostMapping(UPLOAD_DOCUMENT_PATH)
    public List<UploadResult> uploadDocument(@RequestParam("files") List<MultipartFile> files, @AuthenticationPrincipal CustomUserDetails user) {
        return documentService.uploadDocuments(files, user.getUsername());
    }

    /** 文書の情報のリストを取得するAPI */
    @GetMapping(DOCUMENT_DATA_PATH)
    public List<DocumentSummary> documentsData() {
        return documentService.getDocuments();
    }

    /** 文書の処理ステータスを取得するAPI */
    @GetMapping(DOCUMENT_STATUS_PATH)
    public Map<String, Object> documentStatus(@RequestParam("id") Long id) {
        return documentService.getDocumentStatus(id);
    }

    /** 文書を削除するAPI */
    @DeleteMapping(DELETE_DOCUMENT_PATH)
    public Map<String, Object> deleteDocument(@RequestParam("id") Long id) {
        return documentService.deleteDocument(id);
    }
}
