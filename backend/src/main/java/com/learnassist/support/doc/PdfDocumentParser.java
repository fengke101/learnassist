package com.learnassist.support.doc;

import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * PDF 解析。用 PDFBox 按页抽文本。
 *
 * <p>抽不到文本时（扫描件、图片型 PDF）返回空页，由上层把状态标成 FAILED
 * 并提示"这份 PDF 可能是扫描件，暂不支持 OCR"——这比静默成功要好。
 */
@Slf4j
@Component
public class PdfDocumentParser implements DocumentParser {

    @Override
    public List<String> supports() {
        return List.of("pdf");
    }

    @Override
    public ParsedDocument parse(Path file) throws Exception {
        List<ParsedPage> pages = new ArrayList<>();
        int total = 0;

        try (PDDocument doc = Loader.loadPDF(file.toFile())) {
            int pageCount = doc.getNumberOfPages();
            PDFTextStripper stripper = new PDFTextStripper();

            for (int i = 1; i <= pageCount; i++) {
                stripper.setStartPage(i);
                stripper.setEndPage(i);
                String text = stripper.getText(doc);
                if (text == null) {
                    text = "";
                }
                String cleaned = text.replaceAll("\\r\\n", "\n").trim();

                // 按空行分段，段内合并换行（PDF 抽出来的文本每行都断）
                List<String> paragraphs = new ArrayList<>();
                if (!cleaned.isEmpty()) {
                    for (String block : cleaned.split("\n\\s*\n")) {
                        String p = block.replaceAll("\n+", "").trim();
                        if (!p.isEmpty()) {
                            paragraphs.add(p);
                        }
                    }
                }
                total += cleaned.length();
                pages.add(new ParsedPage(i, null, paragraphs));
            }
            log.info("PDF 解析完成：{} 页，{} 字符", pageCount, total);
        }
        return new ParsedDocument(pages, total);
    }
}
