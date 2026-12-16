package com.learnassist.support.doc;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.learnassist.common.exception.BizException;
import com.learnassist.common.exception.ErrorCode;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 浏览器端本地 ASR 的转写结果解析器。
 *
 * <p>前端 Whisper 产出 {@code {"durationMs":12345,"segments":[{"startMs":0,"endMs":3200,"text":"..."}]}}，
 * 随上传表单的 transcript 字段带来、存进 document.pre_transcript；
 * ParseWorker 在解析音频时优先采用它，不再调外部 ASR。
 *
 * <p>每段转成一页（pageNo 从 1 递增），页上带 startMs/endMs —— 分块后写进
 * document_chunk.audio_start_ms/audio_end_ms，证据锚点才能落到真实时间。
 */
@Component
public class AudioTranscriptParser {

    private final ObjectMapper json = new ObjectMapper();

    /** 解析后的转写：文档结构 + 总时长（毫秒，可空） */
    public record Transcript(DocumentParser.ParsedDocument document, Integer durationMs) {
    }

    /** 解析 JSON；空串返回 null（没有预转写）。格式不合法抛 PARAM_INVALID。 */
    public Transcript parse(String transcriptJson) {
        if (transcriptJson == null || transcriptJson.isBlank()) {
            return null;
        }
        JsonNode root;
        try {
            root = json.readTree(transcriptJson);
        } catch (Exception e) {
            throw new BizException(ErrorCode.PARAM_INVALID, "transcript 不是合法的 JSON：" + e.getMessage());
        }
        JsonNode segs = root == null ? null : root.path("segments");
        if (segs == null || !segs.isArray()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "transcript 缺少 segments 数组");
        }

        List<DocumentParser.ParsedPage> pages = new ArrayList<>();
        int pageNo = 1;
        int total = 0;
        int maxEnd = 0;
        for (JsonNode seg : segs) {
            String text = seg.path("text").asText("").trim();
            if (text.isEmpty()) {
                continue;
            }
            Integer start = intOrNull(seg, "startMs");
            Integer end = intOrNull(seg, "endMs");
            pages.add(new DocumentParser.ParsedPage(pageNo++, null, List.of(text), start, end));
            total += text.length();
            if (end != null) {
                maxEnd = Math.max(maxEnd, end);
            }
        }

        Integer durationMs = intOrNull(root, "durationMs");
        if (durationMs == null || durationMs <= 0) {
            durationMs = maxEnd > 0 ? maxEnd : null;
        }
        return new Transcript(new DocumentParser.ParsedDocument(pages, total), durationMs);
    }

    private Integer intOrNull(JsonNode node, String field) {
        JsonNode v = node == null ? null : node.get(field);
        return v != null && v.isNumber() ? v.asInt() : null;
    }
}
