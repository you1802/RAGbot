package you.ragbot.util;

import org.junit.jupiter.api.Test;
import you.ragbot.util.Chunker.ChunkedData;
import you.ragbot.util.TextExtractor.PageText;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Chunker（ページ内完結・最大1,000字・オーバーラップ200字）のテスト
 */
class ChunkerTest {

    private final Chunker chunker = new Chunker();

    private static PageText page(int number, String text) {
        return new PageText(number, text);
    }

    @Test
    void emptyPageList_returnsEmpty() {
        assertTrue(chunker.chunkPages(List.of()).isEmpty());
    }

    @Test
    void blankAndNullPages_returnEmpty() {
        List<ChunkedData> chunks = chunker.chunkPages(List.of(
                page(1, null),
                page(2, "   "),
                page(3, "\n\n")));
        assertTrue(chunks.isEmpty());
    }

    @Test
    void shortPage_becomesOneChunk_withPageNumberAndIndex1() {
        List<ChunkedData> chunks = chunker.chunkPages(List.of(page(5, "短い文章です。")));
        assertEquals(1, chunks.size());
        assertEquals(5, chunks.getFirst().pageNumber());
        assertEquals(1, chunks.getFirst().chunkIndex());
        assertEquals("短い文章です。", chunks.getFirst().content());
    }

    @Test
    void content_isStripped() {
        List<ChunkedData> chunks = chunker.chunkPages(List.of(page(1, "  前後に空白  ")));
        assertEquals(1, chunks.size());
        assertEquals("前後に空白", chunks.getFirst().content());
    }

    @Test
    void exactly1000Chars_oneChunk() {
        List<ChunkedData> chunks = chunker.chunkPages(List.of(page(1, "あ".repeat(1000))));
        assertEquals(1, chunks.size());
        assertEquals(1000, chunks.getFirst().content().length());
    }

    @Test
    void chars1001_twoChunks_secondIs201() {
        List<ChunkedData> chunks = chunker.chunkPages(List.of(page(1, "あ".repeat(1001))));
        assertEquals(2, chunks.size());
        assertEquals(1000, chunks.get(0).content().length());
        // オーバーラップ200字 + 残り1字
        assertEquals(201, chunks.get(1).content().length());
    }

    /** 回帰テスト。 区切り文字のない長い文章で末尾以外が落ちないこと */
    @Test
    void noBreakChars3000_fourChunks_noTextDropped() {
        List<ChunkedData> chunks = chunker.chunkPages(List.of(page(1, "あ".repeat(3000))));
        assertEquals(4, chunks.size());
        assertEquals(List.of(1000, 1000, 1000, 600),
                chunks.stream().map(c -> c.content().length()).toList());
    }

    @Test
    void naturalBreakWithinSearchWindow_endsAtSentence() {
        // 950字目に '。'（探索範囲 900〜1000 の中）→ そこで切れる
        String text = "あ".repeat(950) + "。" + "い".repeat(500);
        List<ChunkedData> chunks = chunker.chunkPages(List.of(page(1, text)));
        assertEquals(951, chunks.getFirst().content().length());
        assertTrue(chunks.getFirst().content().endsWith("。"));
    }

    @Test
    void newlineBreakWithinSearchWindow_endsAtNewline() {
        String text = "あ".repeat(950) + "\n" + "い".repeat(500);
        List<ChunkedData> chunks = chunker.chunkPages(List.of(page(1, text)));
        // strip() で末尾の改行は落ちるため 950字
        assertEquals(950, chunks.getFirst().content().length());
        assertFalse(chunks.getFirst().content().contains("い"));
    }

    @Test
    void fullWidthPeriodBreakWithinSearchWindow_endsThere() {
        String text = "あ".repeat(950) + "．" + "い".repeat(500);
        List<ChunkedData> chunks = chunker.chunkPages(List.of(page(1, text)));
        assertEquals(951, chunks.getFirst().content().length());
        assertTrue(chunks.getFirst().content().endsWith("．"));
    }

    @Test
    void breakOutsideSearchWindow_hardCutAt1000() {
        // '。' は850字目（探索範囲の外）→ 1,000字で硬く切る
        String text = "あ".repeat(850) + "。" + "い".repeat(1149);
        List<ChunkedData> chunks = chunker.chunkPages(List.of(page(1, text)));
        assertEquals(1000, chunks.getFirst().content().length());
    }

    @Test
    void overlapAdjustedToSentenceHead() {
        // 50字の文（49字 + '。'）を60文。2件目のチャンクは文頭から始まるはず
        String sentence = "あ".repeat(49) + "。";
        String text = sentence.repeat(60);
        List<ChunkedData> chunks = chunker.chunkPages(List.of(page(1, text)));
        assertTrue(chunks.size() >= 2);
        // 文頭から始まれば、最初の '。' は49字目に来る
        assertEquals(49, chunks.get(1).content().indexOf('。'));
    }

    @Test
    void multiplePages_chunkIndexSequentialAndPageNumbersPreserved() {
        List<ChunkedData> chunks = chunker.chunkPages(List.of(
                page(1, "あ".repeat(1500)),
                page(2, "い".repeat(1500))));
        assertEquals(4, chunks.size());
        assertEquals(List.of(1, 2, 3, 4),
                chunks.stream().map(ChunkedData::chunkIndex).toList());
        assertEquals(List.of(1, 1, 2, 2),
                chunks.stream().map(ChunkedData::pageNumber).toList());
    }

    @Test
    void chunksDoNotCrossPages() {
        List<ChunkedData> chunks = chunker.chunkPages(List.of(
                page(1, "あ".repeat(900) + "PAGE1END"),
                page(2, "PAGE2START" + "い".repeat(900))));
        for (ChunkedData c : chunks) {
            assertFalse(c.content().contains("PAGE1END") && c.content().contains("PAGE2START"),
                    "chunk must not span pages: " + c);
        }
        assertTrue(chunks.stream().anyMatch(c -> c.content().contains("PAGE1END")));
        assertTrue(chunks.stream().anyMatch(c -> c.content().contains("PAGE2START")));
    }

    /** 番号付きの文が1文も欠落しないこと（オーバーラップで重なるのは可）。 */
    @Test
    void numberedSentences_noneLost() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 60; i++) {
            sb.append(String.format("文%02d", i)).append("あ".repeat(44)).append("。");
        }
        List<ChunkedData> chunks = chunker.chunkPages(List.of(page(1, sb.toString())));
        for (int i = 0; i < 60; i++) {
            String marker = String.format("文%02d", i);
            assertTrue(chunks.stream().anyMatch(c -> c.content().contains(marker)),
                    "missing sentence: " + marker);
        }
    }

    @Test
    void maxChunkSize_neverExceeded() {
        List<String> inputs = List.of(
                "あ".repeat(5000),
                ("あ".repeat(49) + "。").repeat(100),
                "あ".repeat(950) + "。" + "い".repeat(3000));
        for (String input : inputs) {
            for (ChunkedData c : chunker.chunkPages(List.of(page(1, input)))) {
                assertTrue(c.content().length() <= 1000,
                        "chunk too long: " + c.content().length());
            }
        }
    }
}
