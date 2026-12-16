package com.learnassist.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.learnassist.mapper.DocumentChunkMapper;
import com.learnassist.mapper.DocumentMapper;
import com.learnassist.mapper.IngestTaskMapper;
import com.learnassist.model.entity.Document;
import com.learnassist.model.entity.DocumentChunk;
import com.learnassist.model.entity.IngestTask;
import com.learnassist.support.doc.AudioTranscriptParser;
import com.learnassist.support.doc.ChunkSplitter;
import com.learnassist.support.doc.DocumentParser;
import com.learnassist.support.doc.LocalFileStorage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;

/**
 * 文档解析 worker。独立成类是因为 {@code @Async} 在同类内调用不生效。
 *
 * <p>流程：选解析器 → 抽文本 → 切块 → 写 document_chunk → 更新状态。
 * 失败时把 document 标成 FAILED 并把原因写进 error_message，前端能直接展示。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ParseWorker {

    private final DocumentMapper documentMapper;
    private final DocumentChunkMapper chunkMapper;
    private final IngestTaskMapper taskMapper;
    private final LocalFileStorage storage;
    private final ChunkSplitter splitter;
    private final com.learnassist.support.doc.ConceptExtractor conceptExtractor;
    private final List<DocumentParser> parsers;
    private final AudioTranscriptParser transcriptParser;

    @Async("ingestExecutor")
    @Transactional(rollbackFor = Exception.class)
    public void parse(Long documentId) {
        Document doc = documentMapper.selectById(documentId);
        if (doc == null) {
            return;
        }
        long start = System.currentTimeMillis();

        try {
            DocumentParser.ParsedDocument parsed;
            Integer transcriptDurationMs = null;

            boolean fromPreTranscript = "AUDIO".equals(doc.getDocType())
                    && doc.getPreTranscript() != null && !doc.getPreTranscript().isBlank();
            if (fromPreTranscript) {
                // 浏览器本地模型已经转写完：直接用分段结果，不再调外部 ASR
                var transcript = transcriptParser.parse(doc.getPreTranscript());
                parsed = transcript.document();
                transcriptDurationMs = transcript.durationMs();
            } else {
                String ext = extOf(doc.getStorageKey(), doc.getDocType());
                DocumentParser parser = parsers.stream()
                        .filter(p -> p.supports().contains(ext))
                        .findFirst()
                        .orElseThrow(() -> new IllegalStateException(
                                "没有可用的解析器处理 ." + ext + " 文件"));

                // 带上文档所属用户：ExternalAsrParser 要按该用户的配置取 ASR 端点
                parsed = parser.parse(storage.resolve(doc.getStorageKey()), doc.getUserId());
            }

            // 重试时先清掉旧块
            chunkMapper.delete(Wrappers.<DocumentChunk>lambdaQuery()
                    .eq(DocumentChunk::getDocumentId, documentId));

            List<ChunkSplitter.ChunkDraft> drafts = splitter.split(parsed);
            if (drafts.isEmpty()) {
                throw new IllegalStateException(
                        "没有提取到文本，这份文件可能是扫描件或纯图片");
            }

            for (ChunkSplitter.ChunkDraft d : drafts) {
                DocumentChunk chunk = new DocumentChunk();
                chunk.setDocumentId(documentId);
                chunk.setSeq(d.seq());
                chunk.setContent(d.content());
                chunk.setPageNo(d.pageNo());
                chunk.setAudioStartMs(d.startMs());
                chunk.setAudioEndMs(d.endMs());
                chunk.setTokenCount(d.tokenCount());
                chunk.setConcepts(conceptExtractor.extract(d.content()));
                chunk.setReviewState("APPROVED");
                chunk.setCreatedAt(OffsetDateTime.now());
                chunkMapper.insert(chunk);
            }

            // 更新文档
            Document patch = new Document();
            patch.setId(documentId);
            patch.setStatus("READY");
            patch.setProgress(100);
            patch.setPageCount(parsed.pages().size());
            patch.setChunkCount(drafts.size());
            patch.setDurationSec(durationSecOf(drafts, transcriptDurationMs));
            patch.setUpdatedAt(OffsetDateTime.now());
            documentMapper.updateById(patch);

            // error_message 得单独置空：updateById 会跳过 null 字段，
            // 不显式 set 的话，上一次解析失败的原因会一直挂在文档上
            documentMapper.update(null, Wrappers.<Document>lambdaUpdate()
                    .eq(Document::getId, documentId)
                    .set(Document::getErrorMessage, null));

            finishTask(documentId, "DONE", "解析完成，" + drafts.size() + " 个知识块");
            log.info("解析完成 document#{} {} 块 {}ms", documentId, drafts.size(),
                    System.currentTimeMillis() - start);

        } catch (Exception e) {
            log.error("解析失败 document#{}", documentId, e);
            Document patch = new Document();
            patch.setId(documentId);
            patch.setStatus("FAILED");
            patch.setProgress(100);
            patch.setErrorMessage(shorten(e.getMessage()));
            patch.setUpdatedAt(OffsetDateTime.now());
            documentMapper.updateById(patch);
            finishTask(documentId, "FAILED", shorten(e.getMessage()));
        }
    }

    /** 音频时长（秒）：优先用预转写带来的 durationMs，否则取最后一段的 endMs */
    private Integer durationSecOf(List<ChunkSplitter.ChunkDraft> drafts, Integer explicitMs) {
        if (explicitMs != null && explicitMs > 0) {
            return (int) Math.ceil(explicitMs / 1000.0);
        }
        Integer maxEnd = null;
        for (ChunkSplitter.ChunkDraft d : drafts) {
            if (d.endMs() != null && (maxEnd == null || d.endMs() > maxEnd)) {
                maxEnd = d.endMs();
            }
        }
        if (maxEnd == null || maxEnd <= 0) {
            return null;
        }
        return (int) Math.ceil(maxEnd / 1000.0);
    }

    private void finishTask(Long docId, String status, String message) {
        IngestTask task = taskMapper.selectOne(Wrappers.<IngestTask>lambdaQuery()
                .eq(IngestTask::getDocumentId, docId)
                .in(IngestTask::getStatus, List.of("RUNNING", "PENDING"))
                .orderByDesc(IngestTask::getId)
                .last("limit 1"));
        if (task == null) {
            return;
        }
        IngestTask patch = new IngestTask();
        patch.setId(task.getId());
        patch.setStatus(status);
        patch.setProgress(100);
        patch.setMessage(message);
        patch.setFinishedAt(OffsetDateTime.now());
        taskMapper.updateById(patch);
    }

    private String extOf(String storageKey, String docType) {
        if (storageKey != null && storageKey.contains(".")) {
            return storageKey.substring(storageKey.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        }
        return "MARKDOWN".equals(docType) ? "md" : "txt";
    }

    private String shorten(String s) {
        if (s == null) {
            return "未知错误";
        }
        return s.length() <= 200 ? s : s.substring(0, 200);
    }
}
