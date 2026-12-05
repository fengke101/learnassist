package com.learnassist.support.ai.retrieve;

import lombok.Data;

/**
 * 一条检索结果。
 *
 * <p>字段名要与 DocumentChunkMapper 里的 SQL 别名一一对应（下划线转驼峰）。
 */
@Data
public class RetrievalHit {

    private Long chunkId;

    private Long documentId;

    private String docTitle;

    private String content;

    private Integer pageNo;

    private Integer audioStartMs;

    private Double score;

    /** 生成展示用锚点：有页码给 p.37，有音频给 12:35 */
    public String anchor() {
        if (pageNo != null && pageNo > 0) {
            return "p." + pageNo;
        }
        if (audioStartMs != null && audioStartMs > 0) {
            int totalSec = audioStartMs / 1000;
            return "%d:%02d".formatted(totalSec / 60, totalSec % 60);
        }
        return "";
    }
}
