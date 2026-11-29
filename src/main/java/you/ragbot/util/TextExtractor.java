package you.ragbot.util;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * textまたはPDFのバイト配列をページ単位に分割するクラス
 */
@Component
public class TextExtractor {

    /**
     * ページ単位の抽出結果
     * @param pageNumber 1から始まるページ番号
     * @param text 内容のTEXT
     */
    public record PageText(int pageNumber, String text) {}

    /**
     * PDFファイルのバイト配列を１ページごとの文章に分割する
     * @param bytes PDFのバイト配列
     * @return 結果のレコード
     * @throws IOException 分割失敗時にスローされる
     */
    public List<PageText> extractPdf(byte[] bytes) throws IOException {
        try (PDDocument document = Loader.loadPDF(bytes)) {
            PDFTextStripper stripper = new PDFTextStripper();
            List<PageText> pages = new ArrayList<>();
            int pageCount = document.getNumberOfPages();
            for (int page = 1; page <= pageCount; page++) {
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                pages.add(new PageText(page, stripper.getText(document)));
            }
            return pages;
        }
    }

    /**
     * プレーンテキストは全体で１ページ扱いとしてかえす
     * @param bytes textのバイト配列
     * @return 結果のレコード
     */
    public List<PageText> extractText(byte[] bytes) {
        return List.of(new PageText(1, new String(bytes, StandardCharsets.UTF_8)));
    }
}