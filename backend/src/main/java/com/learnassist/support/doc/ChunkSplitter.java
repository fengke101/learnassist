package com.learnassist.support.doc;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 把解析出的段落切成知识块。
 *
 * <p>按段落累积，超过 maxChars 就切一块；段落本身超长时按句号硬切。
 * 每块保留页码与页内序号，这是锚点能落到具体页的依据。
 */
@Component
public class ChunkSplitter {

    /** 单块目标长度。太短检索碎片化，太长检索不精确 */
    private static final int MAX_CHARS = 700;

    public record ChunkDraft(int seq, Integer pageNo, String content, int tokenCount) {
    }

    public List<ChunkDraft> split(DocumentParser.ParsedDocument doc) {
        List<ChunkDraft> out = new ArrayList<>();
        int seq = 0;

        for (DocumentParser.ParsedPage page : doc.pages()) {
            StringBuilder buf = new StringBuilder();

            for (String para : page.paragraphs()) {
                // 单段就超长，先自己切
                if (para.length() > MAX_CHARS) {
                    if (!buf.isEmpty()) {
                        out.add(new ChunkDraft(seq++, page.pageNo(), buf.toString().trim(), estimate(buf)));
                        buf.setLength(0);
                    }
                    for (String piece : hardSplit(para)) {
                        out.add(new ChunkDraft(seq++, page.pageNo(), piece, estimate(piece)));
                    }
                    continue;
                }

                if (buf.length() + para.length() > MAX_CHARS && !buf.isEmpty()) {
                    out.add(new ChunkDraft(seq++, page.pageNo(), buf.toString().trim(), estimate(buf)));
                    buf.setLength(0);
                }
                if (!buf.isEmpty()) {
                    buf.append("\n");
                }
                buf.append(para);
            }

            if (!buf.isEmpty()) {
                out.add(new ChunkDraft(seq++, page.pageNo(), buf.toString().trim(), estimate(buf)));
            }
        }

        return out;
    }

    /** 按句号切超长段落 */
    private List<String> hardSplit(String para) {
        List<String> pieces = new ArrayList<>();
        StringBuilder buf = new StringBuilder();
        for (String sentence : para.split("(?<=[。！？.!?])")) {
            if (buf.length() + sentence.length() > MAX_CHARS && !buf.isEmpty()) {
                pieces.add(buf.toString().trim());
                buf.setLength(0);
            }
            buf.append(sentence);
        }
        if (!buf.isEmpty()) {
            pieces.add(buf.toString().trim());
        }
        return pieces;
    }

    /** 粗估 token：中文约 1 字 1 token，英文约 4 字符 1 token，取折中 */
    private int estimate(CharSequence s) {
        return (int) Math.ceil(s.length() * 0.8);
    }
}
