package you.ragbot.dto;

/**
 * アップロード結果のレスポンス用レコード
 * @param filename ファイル名
 * @param success 成功か失敗か
 * @param message メッセージ
 */
public record UploadResult(String filename, boolean success, String message) {}
