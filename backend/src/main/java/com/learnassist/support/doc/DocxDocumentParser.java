package com.learnassist.support.doc;

import lombok.extern.slf4j.Slf4j;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Word（.docx）解析。
 *
 * <p>DOCX 没有「页」这个概念——分页是渲染时算的，文件里不存页码。
 * 所以按段落数模拟分页：每 25 段算一页。这不是真实页码，
 * 但对「跳到第几页附近」这个使用场景够用，而且比全部塞进第 1 页好。
 *
 * <p>如果哪天需要精确页码，得先渲染成 PDF 再解析，那是另一条路。
 */
@Slf4j
@Component
public class DocxDocumentParser implements DocumentParser {

    /** 每页大约多少段 */
    private static final int PARAS_PER_PAGE = 25;

    @Override
    public List<String> supports() {
        return List.of("docx");
    }

    @Override
    public ParsedDocument parse(Path file) throws Exception {
        List<ParsedPage> pages = new ArrayList<>();
        int total = 0;

        try (InputStream in = Files.newInputStream(file);
             XWPFDocument doc = new XWPFDocument(in)) {

            List<String> current = new ArrayList<>();
            int pageNo = 1;

            for (XWPFParagraph p : doc.getParagraphs()) {
                String text = p.getText();
                if (text == null || text.isBlank()) {
                    continue;
                }
                current.add(text.trim());
                total += text.length();

                if (current.size() >= PARAS_PER_PAGE) {
                    pages.add(new ParsedPage(pageNo++, null, new ArrayList<>(current)));
                    current.clear();
                }
            }
            if (!current.isEmpty()) {
                pages.add(new ParsedPage(pageNo, null, current));
            }
            log.info("DOCX 解析完成：{} 段，模拟分页 {} 页，{} 字符",
                    doc.getParagraphs().size(), pages.size(), total);
        }
        return new ParsedDocument(pages, total);
    }
}
