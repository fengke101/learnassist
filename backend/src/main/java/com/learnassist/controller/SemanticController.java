package com.learnassist.controller;

import com.learnassist.common.exception.BizException;
import com.learnassist.common.exception.ErrorCode;
import com.learnassist.common.result.ApiResult;
import com.learnassist.model.dto.EmbeddingBatchDTO;
import com.learnassist.model.entity.DocumentChunk;
import com.learnassist.service.AuthService;
import com.learnassist.support.ai.retrieve.ChunkVectorMapper;
import com.learnassist.support.ai.retrieve.LocalEmbeddingModel;
import com.learnassist.support.ai.retrieve.VectorRetriever;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 浏览器端本地语义索引（MiniLM 384 维）。
 *
 * <p>推理在浏览器里跑（transformers.js），这里只负责：
 * ① 告诉前端哪些 chunk 还没向量；② 收前端算好的向量、补零到 1536 列宽后写
 * document_embedding（model_key=local-minilm-l6-v2）；③ 报告进度。
 * 检索侧由 {@link VectorRetriever} 在 embedding-mode=semantic 时按同一 model_key 查。
 */
@Slf4j
@Tag(name = "本地语义索引", description = "浏览器端 MiniLM 算好向量后回存，供语义检索")
@RestController
@RequestMapping("/api/semantic")
@RequiredArgsConstructor
public class SemanticController {

    private static final int SEMANTIC_DIM = 384;

    private final ChunkVectorMapper vectorMapper;
    private final AuthService authService;

    @Operation(summary = "语义索引状态")
    @GetMapping("/status")
    public ApiResult<Map<String, Object>> status() {
        Long userId = authService.currentUserId();
        long total = vectorMapper.countUserChunks(userId);
        long missing = vectorMapper.countMissing(userId, VectorRetriever.SEMANTIC_MODEL_KEY);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("modelKey", VectorRetriever.SEMANTIC_MODEL_KEY);
        m.put("total", total);
        m.put("missing", missing);
        return ApiResult.ok(m);
    }

    @Operation(summary = "还没建语义向量的 chunk（前端拿去算 embedding）")
    @GetMapping("/chunks")
    public ApiResult<List<Map<String, Object>>> missingChunks(
            @RequestParam(defaultValue = "8") int limit) {
        Long userId = authService.currentUserId();
        int capped = Math.max(1, Math.min(limit, 50));
        List<DocumentChunk> chunks = vectorMapper.findChunksMissingVector(
                userId, VectorRetriever.SEMANTIC_MODEL_KEY, capped);
        List<Map<String, Object>> out = new ArrayList<>(chunks.size());
        for (DocumentChunk c : chunks) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", c.getId());
            m.put("content", c.getContent());
            out.add(m);
        }
        return ApiResult.ok(out);
    }

    @Operation(summary = "回存浏览器算好的 chunk 向量")
    @PostMapping("/embeddings")
    public ApiResult<Map<String, Object>> save(@RequestBody EmbeddingBatchDTO dto) {
        Long userId = authService.currentUserId();
        if (dto == null || dto.getRows() == null || dto.getRows().isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "没有任何要保存的向量");
        }
        List<Long> ids = dto.getRows().stream()
                .map(EmbeddingBatchDTO.Row::getChunkId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (ids.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "缺少 chunkId");
        }
        Set<Long> owned = new HashSet<>(vectorMapper.findOwnedChunkIds(userId, ids));

        List<Map<String, Object>> rows = new ArrayList<>();
        List<Long> written = new ArrayList<>();
        for (EmbeddingBatchDTO.Row row : dto.getRows()) {
            if (row.getChunkId() == null || !owned.contains(row.getChunkId())) {
                continue;
            }
            List<Float> v = row.getVector();
            if (v == null || v.size() != SEMANTIC_DIM) {
                continue;
            }
            float[] padded = new float[LocalEmbeddingModel.DIM];
            for (int i = 0; i < SEMANTIC_DIM; i++) {
                Float f = v.get(i);
                padded[i] = f == null ? 0f : f;
            }
            Map<String, Object> m = new HashMap<>(2);
            m.put("chunkId", row.getChunkId());
            m.put("vec", LocalEmbeddingModel.toPgLiteral(padded));
            rows.add(m);
            written.add(row.getChunkId());
        }
        if (rows.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "没有可写入的向量（chunk 不属于当前用户或维度不是 384）");
        }
        vectorMapper.deleteByChunkIds(written, VectorRetriever.SEMANTIC_MODEL_KEY);
        vectorMapper.insertBatch(rows, VectorRetriever.SEMANTIC_MODEL_KEY, LocalEmbeddingModel.DIM);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("saved", rows.size());
        out.put("skipped", dto.getRows().size() - rows.size());
        out.put("modelKey", VectorRetriever.SEMANTIC_MODEL_KEY);
        return ApiResult.ok(out);
    }
}
