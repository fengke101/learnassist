package com.learnassist.model.vo;

import lombok.Data;

/** 证据芯片（字段对齐前端 Citation 类型） */
@Data
public class CitationVO {

    private Long chunkId;
    /** 前端叫 docId，不是 documentId */
    private Long docId;
    private String docTitle;
    /** 展示锚点：p.37 / 12:35 */
    private String anchor;
}
