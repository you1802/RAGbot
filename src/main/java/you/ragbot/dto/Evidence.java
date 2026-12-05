package you.ragbot.dto;

/**
 * 回答の根拠のレコード
 * @param filename 根拠の文書のファイル名
 * @param pageNumber 何ページ目か
 * @param content 内容
 * @param similarity 類似度
 */
public record Evidence(String filename, Integer pageNumber, String content, Double similarity) {}
