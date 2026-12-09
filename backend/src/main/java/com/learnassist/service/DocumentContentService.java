package com.learnassist.service;

import java.util.List;
import java.util.Map;

/** 阅读器内容。把 chunk 组装成前端查看器能渲染的结构。 */
public interface DocumentContentService {

    /**
     * @return { docId, pages: [{ pageNo, title, blocks }] }
     */
    Map<String, Object> content(Long userId, Long documentId);
}
