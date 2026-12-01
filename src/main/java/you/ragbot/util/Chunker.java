package you.ragbot.util;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

import static you.ragbot.config.Constants.*;

@Component
public class Chunker {
    /**
     * 最大MAX_CHUNK_SIZEまでで分割したテキストデータ
     * @param pageNumber テキストがあるページ
     * @param chunkIndex チャンクの番号(1から始まる)
     * @param content テキスト
     */
    public record ChunkedData(int pageNumber, int chunkIndex, String content) {}

    /**
     * ページごとにテキストの長さを調べて長文の場合は分割する。
     * @param pages 抽出したページごとのテキストデータ
     * @return 分割後のデータ
     */
    public List<ChunkedData> chunkPages(List<TextExtractor.PageText> pages) {
        List<ChunkedData> chunks = new ArrayList<>();

        int chunkIndex = 0;
        for (TextExtractor.PageText page : pages) {
            String pageText = page.text(); // ページの文章を取得
            if (pageText == null || pageText.isBlank()) continue; // 文章が空の場合は次のページに

            int textLength = pageText.length(); // 文章の長さを取得
            int start = 0;

            while (start < textLength) {
                int tentativeEnd = Math.min(start + MAX_CHUNK_SIZE, textLength); // 仮の終了位置
                int actualEnd = tentativeEnd;

                if (tentativeEnd < textLength) {
                    actualEnd = findNaturalBreak(pageText, tentativeEnd);
                }

                String chunkContent = pageText.substring(start, actualEnd).strip(); // 開始位置から終了位置の文章を取り出して、余分な空白を削除。
                if (!chunkContent.isEmpty()) chunks.add(new ChunkedData(page.pageNumber(), ++chunkIndex, chunkContent)); // 切り出した文章が空でなければチャンクに追加

                if (actualEnd >= textLength) break; // 最後まで到達したらループを抜ける

                int nextStart = Math.max(start + 1, actualEnd - CHUNK_OVERLAP); // 仮の次のチャンクの開始位置
                if (nextStart > start + 1) {
                    nextStart = findNextStart(pageText, nextStart, actualEnd); // できるだけ自然な文章になるように次の位置を調整
                }
                start = nextStart;
            }
        }
        return chunks;
    }

    /**
     * 指定した位置から文書をBREAK_SEARCH_LIMITぶんまでさかのぼって、切りのいい部分を探してかえすヘルパー
     * @param text 元の文章
     * @param tentativeEnd 仮の終了位置
     * @return 結果の終了位置
     */
    private int findNaturalBreak(String text, int tentativeEnd) {
        int searchLimit = tentativeEnd - BREAK_SEARCH_LIMIT; // 区切り文字を探す限界の場所を設定

        for (int i = tentativeEnd - 1; i >= searchLimit; i--) { // 文章の終わりから区切り文字を探す
            char c = text.charAt(i);
            if (c == '。' || c == '\n' || c == '．') { // 区切り文字ならその直後まで含める
                return i + 1;
            }
        }
        return tentativeEnd; // 見つからなければそのままかえす
    }

    /**
     * オーバーラップの開始位置をなるべく分の頭にしてかえすヘルパー
     * @param text 元の文章
     * @param tentativeNextStart 仮の次回の開始位置
     * @param limit チャンクを作成した文章の最後の位置
     * @return 結果の開始位置
     */
    private int findNextStart(String text, int tentativeNextStart, int limit) {
        for (int i = tentativeNextStart; i < limit; i++) {
            char c = text.charAt(i);
            if (c == '。' || c == '\n' || c == '．') {
                return i + 1; // 区切り文字の次の文字からスタート
            }
        }
        return tentativeNextStart; // 見つからなければそのままかえす
    }
}
