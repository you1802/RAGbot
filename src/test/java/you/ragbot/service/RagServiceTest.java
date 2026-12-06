package you.ragbot.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Score;
import org.springframework.data.domain.ScoringFunction;
import org.springframework.data.domain.SearchResult;
import org.springframework.data.domain.SearchResults;
import org.springframework.data.domain.Vector;
import org.springframework.ai.chat.client.ChatClient;
import you.ragbot.entity.Chunk;
import you.ragbot.entity.Document;
import you.ragbot.repository.ChunkRepository;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static you.ragbot.config.Constants.GENERIC_ERROR_MESSAGE;
import static you.ragbot.config.Constants.NO_MATCH_MESSAGE;
import static you.ragbot.config.Constants.RATE_LIMIT_MESSAGE;

/** RagService.answer() の単体テスト。全てモックのため、Flash埋め込みのRPDは消費なし。DBも不要 */
class RagServiceTest {

    private ChatClient chatClient;
    private ChunkRepository chunkRepository;
    private EmbeddingService embeddingService;
    private RagService ragService;

    private Chunk chunk;

    @BeforeEach
    void setUp() {
        chatClient = mock(ChatClient.class, RETURNS_DEEP_STUBS);
        chunkRepository = mock(ChunkRepository.class);
        embeddingService = mock(EmbeddingService.class);
        ragService = new RagService(chatClient, chunkRepository, embeddingService);

        when(embeddingService.embedQuery(anyString())).thenReturn(new float[768]);

        Document document = mock(Document.class);
        when(document.getFilename()).thenReturn("test-manual.pdf");
        chunk = mock(Chunk.class);
        when(chunk.getDocument()).thenReturn(document);
        when(chunk.getPageNumber()).thenReturn(2);
        when(chunk.getContent()).thenReturn("所定労働時間は9時00分から18時00分です。");
    }

    /** 距離0.1（類似度 0.9）のチャンクが1件返る検索結果。 */
    private SearchResults<Chunk> oneHit() {
        return new SearchResults<>(List.of(
                new SearchResult<>(chunk, Score.of(0.1, ScoringFunction.cosine()))));
    }

    private void stubSearch(SearchResults<Chunk> results) {
        when(chunkRepository.searchByEmbeddingNear(
                any(Vector.class), any(Score.class), any(Limit.class)))
                .thenReturn(results);
    }

    private void stubChatContent(String content) {
        when(chatClient.prompt().system(anyString()).user(anyString()).call().content())
                .thenReturn(content);
    }

    private void stubChatThrows(RuntimeException e) {
        when(chatClient.prompt().system(anyString()).user(anyString()).call().content())
                .thenThrow(e);
    }

    @Test
    void answer_withHit_returnsChatAnswerAndSources() {
        stubSearch(oneHit());
        stubChatContent("9時00分〜18時00分です。");

        RagService.Answer answer = ragService.answer("所定労働時間は？", List.of(), null);

        assertEquals("9時00分〜18時00分です。", answer.answer());
        assertEquals(1, answer.retrieved().size());
        assertEquals(0.9, answer.retrieved().get(0).similarity(), 1e-9);
        assertEquals("test-manual.pdf", answer.retrieved().get(0).filename());
    }

    /** lastQuery がない場合は、質問そのものだけを埋め込むこと。 */
    @Test
    void answer_withoutLastQuery_embedsQueryOnly() {
        stubSearch(oneHit());
        stubChatContent("回答");

        ragService.answer("所定労働時間は？", List.of(), null);

        verify(embeddingService).embedQuery(eq("所定労働時間は？"));
    }

    /** lastQuery がある場合は「前回の質問 + 今回の質問」を埋め込むこと（追質問の検索用）。 */
    @Test
    void answer_withLastQuery_embedsConcatenatedQuery() {
        stubSearch(oneHit());
        stubChatContent("はい、勤続年数に応じて付与日数が増えます。");

        RagService.Answer answer = ragService.answer(
                "それって勤務年数で増えるの？",
                List.of("ユーザー: 有給について教えて", "アシスタント: 付与日数は…"),
                "有給について教えて");

        verify(embeddingService).embedQuery(eq("有給について教えて それって勤務年数で増えるの？"));
        assertEquals("はい、勤続年数に応じて付与日数が増えます。", answer.answer());
        assertEquals(1, answer.retrieved().size());
    }

    /** 検索結果が空なら ChatClient（Flash）を呼ばずに NO_MATCH_MESSAGE を返すこと。 */
    @Test
    void answer_noHit_returnsNoMatch_withoutCallingChat() {
        stubSearch(new SearchResults<>(List.of()));

        RagService.Answer answer = ragService.answer("おすすめのラーメン屋は？", List.of(), null);

        assertEquals(NO_MATCH_MESSAGE, answer.answer());
        assertTrue(answer.retrieved().isEmpty());
        verify(chatClient, never()).prompt();
    }

    /**
     * 429 の判定は ApiException(429) のほかに、メッセージの RESOURCE_EXHAUSTED でも行われます
     * （現行 isRateLimited のフォールバック）。ApiException のコンストラクタ形に依存しないよう、
     * このテストではフォールバック側で 429 を再現します。
     */
    @Test
    void answer_rateLimited_returnsRateLimitMessage() {
        stubSearch(oneHit());
        stubChatThrows(new RuntimeException("RESOURCE_EXHAUSTED: quota exceeded"));

        RagService.Answer answer = ragService.answer("所定労働時間は？", List.of(), null);

        assertEquals(RATE_LIMIT_MESSAGE, answer.answer());
        // 429のときはretrievedを空にして返す
        assertTrue(answer.retrieved().isEmpty());
    }

    /** 429 以外の RuntimeException（ネットワーク障害等）では汎用文を返し、例外を投げないこと。 */
    @Test
    void answer_genericFailure_returnsGenericMessage_withoutThrowing() {
        stubSearch(oneHit());
        stubChatThrows(new RuntimeException("connection reset"));

        RagService.Answer answer = ragService.answer("所定労働時間は？", List.of(), null);

        assertEquals(GENERIC_ERROR_MESSAGE, answer.answer());
        // 汎用エラーのときもretrievedを空にして返す
        assertTrue(answer.retrieved().isEmpty());
    }
}
