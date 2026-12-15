package com.learnassist.model.dto;

import lombok.Data;

import java.util.List;

/** 浏览器端本地语义模型算好的 chunk 向量批量回存 */
@Data
public class EmbeddingBatchDTO {

    private List<Row> rows;

    @Data
    public static class Row {
        private Long chunkId;
        /** MiniLM 384 维向量 */
        private List<Float> vector;
    }
}
