package com.learnassist.support.doc;

import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 纯文本 / Markdown 解析。
 *
 * <p>没有页码概念，整篇算第 1 页，锚点退化成 chunk 序号。
 */
@Component
public class TextDocumentParser implements DocumentParser {

    @Override
    public List<String> supports() {
        return List.of("txt", "md", "markdown");
    }

    @Override
    public ParsedDocument parse(Path file) throws Exception {
        String text = Files.readString(file, StandardCharsets.UTF_8)
                .replaceAll("\\r\\n", "\n");

        List<String> paragraphs = new ArrayList<>();
        for (String block : text.split("\n\\s*\n")) {
            String p = block.trim();
            if (!p.isEmpty()) {
                paragraphs.add(p);
            }
        }

        List<ParsedPage> pages = List.of(new ParsedPage(1, null, paragraphs));
        return new ParsedDocument(pages, text.length());
    }
}
