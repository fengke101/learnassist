package com.learnassist.support.doc;

import java.nio.file.Path;
import java.util.List;

/**
 * 文档解析器。把文件拆成带页码的文本块。
 *
 * <p>锚点（页码）必须在解析时记录，事后补不回来——这是「证据锚点」的地基。
 */
public interface DocumentParser {

    /** 支持的扩展名（小写，不带点） */
    List<String> supports();

    /**
     * 解析文件。
     *
     * @return 按页组织的文本块
     */
    ParsedDocument parse(Path file) throws Exception;

    /**
     * 带用户上下文的解析入口：按用户存的配置（如 ASR 端点）在这里取。
     * 默认忽略用户，等同 {@link #parse(Path)}。
     */
    default ParsedDocument parse(Path file, Long userId) throws Exception {
        return parse(file);
    }

    /** 解析结果 */
    record ParsedDocument(List<ParsedPage> pages, int totalChars) {
    }

    /**
     * 一页。
     *
     * <p>startMs / endMs 只对音频类有意义（转写分段在录音里的起止时间，毫秒）；
     * 其它类型为 null。证据锚点靠它从「页码」变成「时间点」。
     */
    record ParsedPage(int pageNo, String title, List<String> paragraphs,
                      Integer startMs, Integer endMs) {
        public ParsedPage(int pageNo, String title, List<String> paragraphs) {
            this(pageNo, title, paragraphs, null, null);
        }
    }
}
