package com.learnassist.service;

import com.learnassist.model.vo.DocumentVO;
import org.springframework.core.io.Resource;
import org.springframework.http.ResponseEntity;

import java.util.Collection;
import java.util.List;

public interface DocumentService {

    /**
     * 分页列表。keyword / type / status / courseId / concept 均可选过滤。
     * concept 只命中概念标签里包含该概念的文档（来自 document_chunk.concepts）。
     */
    PageSlice list(Long userId, String keyword, String type, String status,
                   Long courseId, String concept, String sort, int page, int size);

    List<DocumentVO> recent(Long userId, int limit);

    DocumentVO get(Long userId, Long id);

    /** 按给定 id 顺序批量取 VO（收藏列表用：顺序来自收藏时间，不是文档 id） */
    List<DocumentVO> listByIdsInOrder(Long userId, Collection<Long> documentIds);

    /** 原始文件字节流，阅读器做保真渲染时用 */
    ResponseEntity<Resource> raw(Long userId, Long id);

    /** 分页片段的简单载体 */
    record PageSlice(List<DocumentVO> records, long total, long page, long size) {
    }
}
