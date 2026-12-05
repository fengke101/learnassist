package com.learnassist.service;

import com.learnassist.model.vo.DocumentVO;

import java.util.List;

public interface DocumentService {

    /** 分页列表。keyword / type / status 可选过滤 */
    PageSlice list(Long userId, String keyword, String type, String status,
                   String sort, int page, int size);

    List<DocumentVO> recent(Long userId, int limit);

    DocumentVO get(Long userId, Long id);

    /** 分页片段的简单载体 */
    record PageSlice(List<DocumentVO> records, long total, long page, long size) {
    }
}
