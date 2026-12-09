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

    /** 与前端上传组件的 accept 保持一致 */
    private static final List<String> ALLOWED = List.of("pdf", "txt", "md", "markdown");

    private static final long MAX_BYTES = 100L * 1024 * 1024;

    private final DocumentMapper documentMapper;
    private final IngestTaskMapper taskMapper;
    private final LocalFileStorage storage;
    private final ParseWorker parseWorker;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DocumentVO upload(Long userId, MultipartFile file, Long courseId) {
        if (file == null || file.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请选择要上传的文件");
        }
        if (file.getSize() > MAX_BYTES) {
            throw new BizException(ErrorCode.PARAM_INVALID, "文件不能超过 100MB");
        }

        String original = file.getOriginalFilename() == null ? "未命名" : file.getOriginalFilename();
        String ext = extOf(original);
        if (!ALLOWED.contains(ext)) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "暂不支持 ." + ext + " 格式，当前支持 PDF / TXT / Markdown");
        }

        String key = storage.store(userId, file, ext);

        Document doc = new Document();
        doc.setUserId(userId);
        doc.setCourseId(courseId);
        doc.setTitle(original);
        doc.setDocType(typeOf(ext));
        doc.setStatus("PARSING");
        doc.setProgress(5);
        doc.setSizeBytes(file.getSize());
        doc.setStorageKey(key);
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
            case "md", "markdown" -> "MARKDOWN";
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
