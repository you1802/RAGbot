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
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static you.ragbot.config.Constants.GENERIC_ERROR_MESSAGE;
import static you.ragbot.config.Constants.NO_MATCH_MESSAGE;
import static you.ragbot.config.Constants.RATE_LIMIT_MESSAGE;

/**　RagService.answer()の単体テスト。全てモックのため、Flashと埋め込みのRPDの消費なし。DBも不要。　*/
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

    /** 距離0.1類似度 0.9のチャンクが1件返る検索結果。 */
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

        RagService.Answer answer = ragService.answer("所定労働時間は？", List.of());

        assertEquals("9時00分〜18時00分です。", answer.answer());
        assertEquals(1, answer.retrieved().size());
        assertEquals(0.9, answer.retrieved().get(0).similarity(), 1e-9);
        assertEquals("test-manual.pdf", answer.retrieved().get(0).filename());
    }

    /** 検索結果が空ならChatClient（Flash）を呼ばずにNO_MATCH_MESSAGEを返すこと。 */
    @Test
    void answer_noHit_returnsNoMatch_withoutCallingChat() {
        stubSearch(new SearchResults<>(List.of()));

        RagService.Answer answer = ragService.answer("おすすめのラーメン屋は？", List.of());

        assertEquals(NO_MATCH_MESSAGE, answer.answer());
        assertTrue(answer.retrieved().isEmpty());
        verify(chatClient, never()).prompt();
    }

    /**　429の判定チェック。ApiException(429)のほかに、メッセージのRESOURCE_EXHAUSTEDでも行われる。　*/
    @Test
    void answer_rateLimited_returnsRateLimitMessage() {
        stubSearch(oneHit());
        stubChatThrows(new RuntimeException("RESOURCE_EXHAUSTED: quota exceeded"));

        RagService.Answer answer = ragService.answer("所定労働時間は？", List.of());

        assertEquals(RATE_LIMIT_MESSAGE, answer.answer());
        // 429のときはretrievedを空にして返す。
        assertTrue(answer.retrieved().isEmpty());
    }

    /** 429以外のRuntimeException（ネットワーク障害等）では汎用文を返し、例外を投げないこと。 */
    @Test
    void answer_genericFailure_returnsGenericMessage_withoutThrowing() {
        stubSearch(oneHit());
        stubChatThrows(new RuntimeException("connection reset"));

        RagService.Answer answer = ragService.answer("所定労働時間は？", List.of());

        assertEquals(GENERIC_ERROR_MESSAGE, answer.answer());
        // 汎用エラーのときもretrievedを空にして返す。
        assertTrue(answer.retrieved().isEmpty());
    }
}
