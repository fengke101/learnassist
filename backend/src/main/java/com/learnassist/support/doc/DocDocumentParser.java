package com.learnassist.support.doc;

import lombok.extern.slf4j.Slf4j;
import org.apache.poi.hwpf.HWPFDocument;
import org.apache.poi.hwpf.extractor.WordExtractor;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Word（.doc，97-2003 二进制格式）解析。
 *
 * <p>和 DOCX 一样，文件里不存分页，所以按段落数模拟分页。
 *
 * <p>HWPF 抽出来的是整篇纯文本，段落之间用 \r 分隔——不能按 \n 切，
 * 老 Word 文档里 \n 是软换行，按它切会把一段拆成一堆碎行。
 */
@Slf4j
@Component
public class DocDocumentParser implements DocumentParser {

    /** 每页大约多少段 */
    private static final int PARAS_PER_PAGE = 25;

    @Override
    public List<String> supports() {
        return List.of("doc");
    }

    @Override
    public ParsedDocument parse(Path file) throws Exception {
        List<ParsedPage> pages = new ArrayList<>();
        int total = 0;

        try (InputStream in = Files.newInputStream(file);
             HWPFDocument doc = new HWPFDocument(in);
             WordExtractor extractor = new WordExtractor(doc)) {

            List<String> current = new ArrayList<>();
            int pageNo = 1;

            for (String raw : extractor.getParagraphText()) {
                String text = raw == null ? "" : raw.replaceAll("[\\r\\u000b\\u000c\\u0007]", "").trim();
                if (text.isEmpty()) {
                    continue;
                }
                current.add(text);
                total += text.length();

                if (current.size() >= PARAS_PER_PAGE) {
                    pages.add(new ParsedPage(pageNo++, null, new ArrayList<>(current)));
                    current.clear();
                }
            }
            if (!current.isEmpty()) {
                pages.add(new ParsedPage(pageNo, null, current));
            }
            log.info("DOC 解析完成：模拟分页 {} 页，{} 字符", pages.size(), total);
        }
        return new ParsedDocument(pages, total);
    }
}
