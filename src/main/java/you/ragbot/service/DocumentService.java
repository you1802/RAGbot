package you.ragbot.service;

import lombok.RequiredArgsConstructor;
import org.apache.tika.Tika;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import you.ragbot.dto.UploadResult;
import you.ragbot.entity.Document;
import you.ragbot.entity.projection.DocumentStatusProjection;
import you.ragbot.exception.DocumentSaveFailException;
import you.ragbot.repository.DocumentRepository;
import you.ragbot.security.annotation.IsAdmin;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static you.ragbot.config.Constants.ALLOWED_MIME_TYPES;
import static you.ragbot.config.Constants.DOCUMENTS_PATH;

@Service
@RequiredArgsConstructor
public class DocumentService {
    private final DocumentRepository documentRepository;
    private final Tika tika;

    private final DocumentIngestionService documentIngestionService;

    /**
     * ファイル形式のチェックなどを行い適正ならアップロード処理を行うメソッド。
     * @param files マルチパートファイルリスト
     * @param username ユーザー名
     * @return 結果のリスト
     */
    @IsAdmin
    public List<UploadResult> uploadDocuments(List<MultipartFile> files, String username) {
        List<UploadResult> results = new ArrayList<>();

        files.forEach(file -> {
            Document document = null;
            try {
                if (file.isEmpty()) { // ファイルが空の時
                    throw new DocumentSaveFailException("ファイルが空です。");
                }
                byte[] fileBytes;

                try {
                    fileBytes = file.getBytes(); //ファイルのバイト配列を取得
                } catch (IOException e) { //IOExceptionを変換
                    throw new DocumentSaveFailException("ファイルの読み込みに失敗しました");
                }

                String mimeType = tika.detect(fileBytes);
                if (!ALLOWED_MIME_TYPES.contains(mimeType)) throw new DocumentSaveFailException("許可されてないファイル形式です。"); // MIMEタイプを判別してアップロード許可されてるものかどうかチェック

                String sanitizedName = sanitizeFilename(file.getOriginalFilename()); // ファイル名を無害化

                try { // リポジトリの自動採番(ID)をファイル名にするためにさきにsaveする。
                    document = documentRepository.save(Document.builder()
                            .filename(sanitizedName)
                            .fileSize(file.getSize())
                            .status(Document.Status.PENDING)
                            .uploadedBy(username)
                            .createdAt(LocalDateTime.now())
                            .build());
                } catch (Exception _) { // DBエラーを一括変換
                    throw new DocumentSaveFailException("データベース書き込みエラーです。");
                }

                try {
                    Files.write(Path.of(DOCUMENTS_PATH, String.valueOf(document.getId())), fileBytes); // ファイルの書き込み
                    documentIngestionService.processAsync(document.getId(), fileBytes, mimeType); // ファイルの処理は非同期で行う
                } catch (IOException e) {
                    throw new DocumentSaveFailException("ファイル書き込みエラーです。");
                }

                results.add(UploadResult.builder() // 成功した情報を結果に追加
                                .filename(sanitizedName)
                                .success(true)
                                .message("アップロードに成功しました。")
                        .build());

            } catch (DocumentSaveFailException e) {
                results.add(UploadResult.builder() // 例外時は中断せずに情報を結果に追加
                                .filename(file.getOriginalFilename())
                                .success(false)
                                .message(e.getMessage())
                                .build());
                if (document != null) { // DB書き込み済みの場合
                    try {
                        documentRepository.delete(document); // DBから情報を削除
                    } catch (Exception _) {}
                    try {
                        Files.deleteIfExists(Path.of(DOCUMENTS_PATH, String.valueOf(document.getId()))); // ファイルの残骸がある場合は削除
                    } catch (Exception _) {}
                }
            }
        });
        return results;
    }

    /**
     * アップロードしたドキュメント一覧を取得する
     * @return ドキュメントの情報リスト
     */
    @IsAdmin
    public List<Document> getDocuments() {
        return documentRepository.findAll();
    }

    /**
     * ドキュメントidのステータスを取得する
     * @param id id
     * @return 結果のマップ
     */
    @IsAdmin
    public Map<String, Object> getDocumentStatus(long id) {
        DocumentStatusProjection status = documentRepository.findById(id, DocumentStatusProjection.class).orElse(null);
        if (status != null) { // 対象のドキュメントが存在する場合はcode200とステータスを返す
            return Map.of("code", 200,
                    "status", status.getStatus());
        } else {
            return Map.of("code", 400); // 存在しない場合はcode400
        }
    }

    /**
     * アップロードした文書を削除する
     * @param id 文書のID
     * @return 結果が入ったマップ
     */
    @IsAdmin
    public Map<String, Object> deleteDocument(@RequestParam("id") Long id) {
        if (!documentRepository.existsById(id)) return Map.of( // 対象のファイル情報が存在しない場合
                "code", 400,
                "message", "対象のファイルが存在しません"
        );
        try {
            documentRepository.deleteById(id); // DBから情報を削除
        } catch (Exception e) {
            return Map.of("code", 400,
                    "message", "SQLエラー。");
        }
        try {
            Files.deleteIfExists(Path.of(DOCUMENTS_PATH, String.valueOf(id))); // ファイルの実態を削除
        } catch (Exception e) {
            return Map.of("code", 400,
                    "message", "ファイルの実態の削除に失敗しました。");
        }
        return Map.of("code", 200,
                "message", "削除に成功しました。");
    }

    /**
     * ファイル名をサニタイズする
     * @param filename ファイル名
     * @return 無害化されたファイル名
     */
    private String sanitizeFilename(String filename) {
        if (filename == null || filename.isBlank()) return "unnamed"; //NULL・空・空白のみの場合はunnamed
        String sanitized = filename.replaceAll("\\p{Cntrl}", "") // 制御文字を除去
                .replace(" ", "-"); //スペースは-に変換
        if (sanitized.isEmpty()) return "unnamed"; //制御文字のみのファイルの場合空になるのでその時はunnamed
        return sanitized.length() > 255 ? sanitized.substring(0, 255) : sanitized; //ファイル名は２５５文字まで
    }
}