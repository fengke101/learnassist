package com.learnassist.support.doc;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.learnassist.mapper.DocumentChunkMapper;
import com.learnassist.model.entity.DocumentChunk;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 概念标签回填：V8 加 concepts 列之前解析的知识块（或解析时没抽到标签的空块）没有概念，
 * 文档库按概念筛选就查不到它们。启动后对 concepts 为空的知识块用同一个 ConceptExtractor 补抽一次。
 *
 * <p>只处理空值、幂等；失败只记日志不影响启动。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ConceptBackfillRunner implements ApplicationRunner {

    private final DocumentChunkMapper chunkMapper;
    private final ConceptExtractor conceptExtractor;

    @Override
    public void run(ApplicationArguments args) {
        try {
            List<DocumentChunk> rows = chunkMapper.selectList(Wrappers.<DocumentChunk>lambdaQuery()
                    .and(w -> w.isNull(DocumentChunk::getConcepts).or().eq(DocumentChunk::getConcepts, ""))
                    .last("limit 2000"));
            int fixed = 0;
            for (DocumentChunk c : rows) {
                if (c.getContent() == null || c.getContent().isBlank()) {
                    continue;
                }
                String tags = conceptExtractor.extract(c.getContent());
                if (tags == null || tags.isBlank()) {
                    continue;
                }
                DocumentChunk patch = new DocumentChunk();
                patch.setId(c.getId());
                patch.setConcepts(tags);
                chunkMapper.updateById(patch);
                fixed++;
            }
            if (fixed > 0) {
                log.info("概念标签回填完成：{} 个知识块", fixed);
            }
        } catch (Exception e) {
            log.warn("概念标签回填失败（不影响启动）：{}", e.getMessage());
        }
    }
}
