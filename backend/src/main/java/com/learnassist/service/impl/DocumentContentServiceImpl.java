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
        return out;
    }
}
