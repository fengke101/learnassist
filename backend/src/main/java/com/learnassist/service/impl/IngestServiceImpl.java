package com.learnassist.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.learnassist.common.exception.BizException;
import com.learnassist.common.exception.ErrorCode;
import com.learnassist.mapper.DocumentMapper;
import com.learnassist.mapper.IngestTaskMapper;
import com.learnassist.model.entity.Document;
import com.learnassist.model.entity.IngestTask;
import com.learnassist.model.vo.DocumentVO;
import com.learnassist.service.IngestService;
import com.learnassist.support.doc.AudioTranscriptParser;
import com.learnassist.support.doc.LocalFileStorage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;

@Slf4j
@Service
@RequiredArgsConstructor
public class IngestServiceImpl implements IngestService {

    /**
     * 能交给 ParseWorker 的格式。
     *
     * <p>图片与音频没有本地解析器——解析阶段会调用外部 OCR / ASR 端点。
     * 端点没配时解析失败、原因写进 error_message，但上传与原始文件保存不受影响：
     * 文件先进系统，配上端点后点「重新解析」就能补出文本。
     */
    private static final List<String> PARSABLE = List.of(
            "pdf", "txt", "md", "markdown", "docx", "doc",
            "pptx", "ppt", "png", "jpg", "jpeg", "webp", "mp3", "wav", "m4a");

    private static final long MAX_BYTES = 100L * 1024 * 1024;

    private final DocumentMapper documentMapper;
    private final IngestTaskMapper taskMapper;
    private final LocalFileStorage storage;
    private final ParseWorker parseWorker;
    private final AudioTranscriptParser transcriptParser;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DocumentVO upload(Long userId, MultipartFile file, Long courseId) {
        return upload(userId, file, courseId, null);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DocumentVO upload(Long userId, MultipartFile file, Long courseId, String transcript) {
        if (file == null || file.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请选择要上传的文件");
        }

        // 浏览器端本地 ASR 的预转写（可选）：格式校验放在最前面，不合法立刻拒绝、不落盘
        String preTranscript = null;
        String transcriptText = transcript == null ? "" : transcript.trim();
        if (!transcriptText.isEmpty()) {
            if (transcriptText.length() > 2 * 1024 * 1024) {
                throw new BizException(ErrorCode.PARAM_INVALID, "转写结果太大（上限 2MB）");
            }
            transcriptParser.parse(transcriptText);
            preTranscript = transcriptText;
        }
        if (file.getSize() > MAX_BYTES) {
            throw new BizException(ErrorCode.PARAM_INVALID, "文件不能超过 100MB");
        }

        String original = file.getOriginalFilename() == null ? "未命名" : file.getOriginalFilename();
        String ext = extOf(original);

        if (!PARSABLE.contains(ext)) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "暂不支持 ." + ext + " 格式，当前支持 PDF / Word / TXT / Markdown / PPT / 图片 / 音频");
        }

        String key = storage.store(userId, file, ext);

        Document doc = new Document();
        doc.setUserId(userId);
        doc.setCourseId(courseId);
        doc.setTitle(original);
        doc.setDocType(typeOf(ext));
        // 所有支持的格式都进解析队列，能不能抽出文本交给 ParseWorker 判断：
        // 成功 → READY，失败 → FAILED + error_message。上传接口不等解析结果，
        // 所以 OCR / ASR 端点没配也只是解析失败，不会把上传拦掉。
        doc.setStatus("PARSING");
        doc.setProgress(5);
        doc.setSizeBytes(file.getSize());
        doc.setStorageKey(key);
        doc.setPreTranscript(preTranscript);
        doc.setChunkCount(0);
        doc.setCreatedAt(OffsetDateTime.now());
        doc.setUpdatedAt(OffsetDateTime.now());
        documentMapper.insert(doc);

        createTask(userId, doc.getId(), "PARSE");
        // 必须等事务提交后再触发异步解析：
        // 否则异步线程查不到刚插入的 document（未提交对其它连接不可见）
        triggerAfterCommit(doc.getId());

        log.info("文档已上传 id={} name={} size={}B", doc.getId(), original, file.getSize());
        return toVO(doc);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DocumentVO createBlank(Long userId, String title) {
        Document doc = new Document();
        doc.setUserId(userId);
        doc.setTitle(title == null || title.isBlank() ? "未命名文档" : title.trim());
        doc.setDocType("MARKDOWN");
        doc.setStatus("READY");
        doc.setProgress(100);
        doc.setChunkCount(0);
        doc.setCreatedAt(OffsetDateTime.now());
        doc.setUpdatedAt(OffsetDateTime.now());
        documentMapper.insert(doc);
        return toVO(doc);
    }

    @Override
    public void retry(Long userId, Long documentId) {
        Document doc = getOwned(userId, documentId);
        if (doc.getStorageKey() == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "这份文档没有原始文件，无法重新解析");
        }
        patchStatus(doc.getId(), "PARSING", 5, null);
        createTask(userId, doc.getId(), "PARSE");
        parseWorker.parse(doc.getId());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void remove(Long userId, Long documentId) {
        Document doc = getOwned(userId, documentId);
        // 外键 ON DELETE CASCADE 会带走 chunk 与 task
        documentMapper.deleteById(doc.getId());
        if (doc.getStorageKey() != null) {
            storage.delete(doc.getStorageKey());
        }
        log.info("文档已删除 id={}", documentId);
    }

    /* ==================== 内部 ==================== */

    /** 事务提交后再跑解析；没有事务时直接跑 */
    private void triggerAfterCommit(Long documentId) {
        if (org.springframework.transaction.support.TransactionSynchronizationManager
                .isSynchronizationActive()) {
            org.springframework.transaction.support.TransactionSynchronizationManager
                    .registerSynchronization(
                            new org.springframework.transaction.support.TransactionSynchronization() {
                                @Override
                                public void afterCommit() {
                                    parseWorker.parse(documentId);
                                }
                            });
        } else {
            parseWorker.parse(documentId);
        }
    }

    private Document getOwned(Long userId, Long id) {
        Document doc = documentMapper.selectById(id);
        if (doc == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "文档不存在");
        }
        if (!userId.equals(doc.getUserId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权访问该文档");
        }
        return doc;
    }

    private void patchStatus(Long id, String status, int progress, String error) {
        Document patch = new Document();
        patch.setId(id);
        patch.setStatus(status);
        patch.setProgress(progress);
        patch.setErrorMessage(error);
        patch.setUpdatedAt(OffsetDateTime.now());
        documentMapper.updateById(patch);
    }

    private void createTask(Long userId, Long docId, String type) {
        IngestTask task = new IngestTask();
        task.setUserId(userId);
        task.setDocumentId(docId);
        task.setTaskType(type);
        task.setStatus("RUNNING");
        task.setProgress(0);
        task.setStartedAt(OffsetDateTime.now());
        task.setCreatedAt(OffsetDateTime.now());
        taskMapper.insert(task);
    }

    private String extOf(String filename) {
        int dot = filename.lastIndexOf('.');
        return dot < 0 ? "" : filename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private String typeOf(String ext) {
        return switch (ext) {
            case "pdf" -> "PDF";
            case "txt", "md", "markdown" -> "MARKDOWN";
            case "docx", "doc" -> "DOCX";
            case "pptx", "ppt" -> "PPTX";
            case "png", "jpg", "jpeg", "webp" -> "IMAGE";
            case "mp3", "wav", "m4a" -> "AUDIO";
            default -> "DOCX";
        };
    }

    private DocumentVO toVO(Document d) {
        DocumentVO vo = new DocumentVO();
        vo.setId(d.getId());
        vo.setTitle(d.getTitle());
        vo.setType(d.getDocType());
        vo.setStatus(d.getStatus());
        vo.setProgress(d.getProgress());
        vo.setPageCount(d.getPageCount());
        vo.setSizeBytes(d.getSizeBytes());
        vo.setChunkCount(d.getChunkCount());
        vo.setUpdatedAt(d.getUpdatedAt());
        vo.setErrorMessage(d.getErrorMessage());
        return vo;
    }
}
