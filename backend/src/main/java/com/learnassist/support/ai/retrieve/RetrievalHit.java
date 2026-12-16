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

    /** 生成展示用锚点：音频块带真实起始毫秒给 12:35，否则有页码给 p.37 */
    public String anchor() {
        // 音频优先：音频块的 pageNo 是分段序号（内部用），对外要说的是「录音的第几分几秒」
        if (audioStartMs != null) {
            int totalSec = Math.max(0, audioStartMs / 1000);
            return "%d:%02d".formatted(totalSec / 60, totalSec % 60);
        }
        if (pageNo != null && pageNo > 0) {
            return "p." + pageNo;
        }
        return "";
    }
}
