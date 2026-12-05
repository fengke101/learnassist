package com.learnassist.support.ai.cite;

import lombok.Data;

/** 回答里引用到的一条资料 */
@Data
public class Citation {

    /** 回答里出现的编号，如 [2] 里的 2 */
    private Integer index;

    private Long chunkId;

    private Long documentId;

    private String docTitle;

    /** 展示锚点：p.37 / 12:35 */
    private String anchorText;
}
