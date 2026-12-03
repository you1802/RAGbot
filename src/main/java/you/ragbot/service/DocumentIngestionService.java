package you.ragbot.service;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import you.ragbot.entity.Chunk;
import you.ragbot.entity.Document;
import you.ragbot.repository.ChunkRepository;
import you.ragbot.repository.DocumentRepository;
import you.ragbot.util.Chunker;
import you.ragbot.util.TextExtractor;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class DocumentIngestionService {
    private final DocumentRepository documentRepository;
    private final ChunkRepository chunkRepository;
    private final TextExtractor textExtractor;
    private final Chunker chunker;
    private final EmbeddingService embeddingService;

    @Async
    public void processAsync(long documentId, byte[] fileBytes, String mimeType) {
        List<TextExtractor.PageText> pageText;
        try {
            pageText = switch (mimeType) { // ページごとにテキストを抽出する
                case "application/pdf" -> textExtractor.extractPdf(fileBytes);
                case "text/plain" -> textExtractor.extractText(fileBytes);
                default -> throw new IOException();
            };
        } catch (IOException e) {
            documentRepository.updateStatusById(documentId, Document.Status.FAILED); return; // エラー時はDBのステータスを失敗に
        }

        List<Chunker.ChunkedData> chunkedData = chunker.chunkPages(pageText); // テキストを分割する
        if (chunkedData.isEmpty()) {
            documentRepository.updateStatusById(documentId, Document.Status.FAILED); return; // 分割したものが空の場合はステータスを失敗に
        }

        List<String> texts = chunkedData.stream().map(Chunker.ChunkedData::content).toList(); // チャンクからテキストを抽出してリストに
        List<float[]> vectors = embeddingService.embedAll(texts); // テキスト埋め込みを実行
        chunkRepository.deleteByDocumentId(documentId); // 再処理時の重複防止

        List<Chunk> chunks = new ArrayList<>();
        for (int i = 0; i < chunkedData.size(); i++) { // すべてのデータをビルドしてDBに保存
            chunks.add(Chunk.builder()
                    .document(documentRepository.getReferenceById(documentId))
                    .chunkIndex(chunkedData.get(i).chunkIndex())
                    .content(chunkedData.get(i).content())
                    .pageNumber(chunkedData.get(i).pageNumber())
                    .embedding(vectors.get(i))
                    .build());
        }
        chunkRepository.saveAll(chunks);

        documentRepository.updateStatusById(documentId, Document.Status.COMPLETED); // 完了時にステータスを完了に
    }
}
