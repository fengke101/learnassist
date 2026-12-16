package com.learnassist.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.learnassist.common.exception.BizException;
import com.learnassist.common.exception.ErrorCode;
import com.learnassist.mapper.DocumentChunkMapper;
import com.learnassist.mapper.DocumentMapper;
import com.learnassist.model.entity.Document;
import com.learnassist.model.entity.DocumentChunk;
import com.learnassist.service.DocumentContentService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * 阅读器内容组装。
 *
 * <p>每个 chunk 变成一个 paragraph 块，按 page_no 分组。
 * 前端查看器（PdfViewer / MarkdownViewer）不认识 chunk，只认识 pages + blocks。
 */
@Service
@RequiredArgsConstructor
public class DocumentContentServiceImpl implements DocumentContentService {

    private final DocumentMapper documentMapper;
    private final DocumentChunkMapper chunkMapper;

    @Override
    public Map<String, Object> content(Long userId, Long documentId) {
        Document doc = documentMapper.selectById(documentId);
        if (doc == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "文档不存在");
        }
        if (!userId.equals(doc.getUserId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权访问该文档");
        }
        if (!"READY".equals(doc.getStatus())) {
            throw new BizException(ErrorCode.DOC_PARSE_FAILED,
                    "文档还没解析完成（当前状态：" + doc.getStatus() + "）");
        }

        List<DocumentChunk> chunks = chunkMapper.selectList(Wrappers.<DocumentChunk>lambdaQuery()
                .eq(DocumentChunk::getDocumentId, documentId)
                .orderByAsc(DocumentChunk::getSeq));

        // 按页码分组，页码为空时归到第 1 页
        Map<Integer, List<DocumentChunk>> byPage = new TreeMap<>();
        for (DocumentChunk c : chunks) {
            int page = c.getPageNo() == null || c.getPageNo() < 1 ? 1 : c.getPageNo();
            byPage.computeIfAbsent(page, k -> new ArrayList<>()).add(c);
        }

        List<Map<String, Object>> pages = new ArrayList<>();
        for (var entry : byPage.entrySet()) {
            List<Map<String, Object>> blocks = new ArrayList<>();
            for (DocumentChunk c : entry.getValue()) {
                Map<String, Object> block = new LinkedHashMap<>();
                block.put("kind", "paragraph");
                block.put("text", c.getContent());
                block.put("chunkId", c.getId());
                blocks.add(block);
            }
            Map<String, Object> page = new LinkedHashMap<>();
            page.put("pageNo", entry.getKey());
            page.put("title", "第 " + entry.getKey() + " 页");
            page.put("blocks", blocks);
            pages.add(page);
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("docId", doc.getId());
        out.put("title", doc.getTitle());
        out.put("pages", pages);

        // 图片与音频的查看器走的是另一套字段：ImageViewer 读 images，
        // AudioViewer 读 transcript + durationMs。只给 pages 它们会渲染成空白，
        // 所以这里按文档类型补上。
        if ("IMAGE".equals(doc.getDocType())) {
            out.put("images", List.of("/api/documents/" + doc.getId() + "/raw"));
        }
        if ("AUDIO".equals(doc.getDocType())) {
            List<Map<String, Object>> transcript = toTranscript(chunks);
            out.put("transcript", transcript);
            out.put("durationMs", audioDurationMs(doc, transcript));
        }
        return out;
    }

    /**
     * 音频转写分段。
     *
     * <p>优先用知识块上的真实音频时间（audio_start_ms / audio_end_ms）：云端 ASR 返回时间段、
     * 浏览器本地 Whisper 带时间戳，都在解析时写进 chunk。老数据没有时间戳时按每块 30 秒顺延兜底，
     * 至少保证播放器还有一条能用的时间轴。
     */
    private List<Map<String, Object>> toTranscript(List<DocumentChunk> chunks) {
        List<Map<String, Object>> out = new ArrayList<>();
        int cursor = 0;
        for (DocumentChunk c : chunks) {
            int start = c.getAudioStartMs() != null ? c.getAudioStartMs() : cursor;
            int end = c.getAudioEndMs() != null ? c.getAudioEndMs() : start + 30_000;
            end = Math.max(start, end);
            Map<String, Object> seg = new LinkedHashMap<>();
            seg.put("id", c.getId());
            seg.put("startMs", start);
            seg.put("endMs", end);
            seg.put("text", c.getContent() == null ? "" : c.getContent());
            out.add(seg);
            cursor = Math.max(cursor, end);
        }
        return out;
    }

    /** 音频总时长：文档上的 duration_sec 优先，其次最后一段 endMs，最后按段数 × 30 秒 */
    private int audioDurationMs(Document doc, List<Map<String, Object>> transcript) {
        if (doc.getDurationSec() != null && doc.getDurationSec() > 0) {
            return doc.getDurationSec() * 1000;
        }
        int maxEnd = 0;
        for (Map<String, Object> seg : transcript) {
            Object e = seg.get("endMs");
            if (e instanceof Number n) {
                maxEnd = Math.max(maxEnd, n.intValue());
            }
        }
        if (maxEnd > 0) {
            return maxEnd;
        }
        return Math.max(1, transcript.size()) * 30_000;
    }
}
