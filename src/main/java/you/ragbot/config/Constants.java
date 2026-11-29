package you.ragbot.config;

import java.util.Set;

/**
 * 共通定数のクラス
 */
public class Constants {
    // -------- エンドポイント ---------
    public static final String LOGIN_PAGE = "/login";
    public static final String USER_PAGE = "/user/home";
    public static final String ADMIN_PAGE = "/admin/home";

    // -------- API --------
    public static final String LOGIN_PATH = "/api/login";

    // -------- user専用 -------
    public static final String CHAT_PATH = "/user/api/chat";
    public static final String CONVERSIONS_PATH = "/user/api/conversations";
    public static final String DELETE_CONVERSION_PATH = "/user/api/delete_conversation";

    // -------- admin専用 --------
    public static final String UPLOAD_DOCUMENT_PATH = "/admin/api/document_upload";
    public static final String DOCUMENT_DATA_PATH = "/admin/api/document";
    public static final String DOCUMENT_STATUS_PATH = "/admin/api/document_status";
    public static final String DELETE_DOCUMENT_PATH = "/admin/api/document_delete";

    // -------- 権限 --------
    public static final String AUTH_USER = "USER";
    public static final String AUTH_ADMIN = "ADMIN";

    // -------- その他の設定用定数 --------
    public static final String DOCUMENTS_PATH = "documents"; // 文書の実態の保存場所

    public static final Set<String> ALLOWED_MIME_TYPES = Set.of( // 許可されたMIMEタイプ
            "text/plain", // テキスト
            "application/pdf" // PDF
    );
}
