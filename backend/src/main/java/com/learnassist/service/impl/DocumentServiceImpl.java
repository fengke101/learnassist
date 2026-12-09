package com.learnassist.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.learnassist.common.exception.BizException;
import com.learnassist.common.exception.ErrorCode;
import com.learnassist.mapper.DocumentMapper;
import com.learnassist.model.entity.Document;
import com.learnassist.model.vo.DocumentVO;
import com.learnassist.service.DocumentService;
import com.learnassist.support.doc.LocalFileStorage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentServiceImpl extends ServiceImpl<DocumentMapper, Document>
        implements DocumentService {

    private final LocalFileStorage storage;

    @Override
    public PageSlice list(Long userId, String keyword, String type, String status,
                          String sort, int page, int size) {
        var q = Wrappers.<Document>lambdaQuery().eq(Document::getUserId, userId);

        if (keyword != null && !keyword.isBlank()) {
            q.like(Document::getTitle, keyword.trim());
        }
        if (type != null && !type.isBlank() && !"ALL".equalsIgnoreCase(type)) {
            q.eq(Document::getDocType, type.toUpperCase());
        }
        if (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status)) {
            q.eq(Document::getStatus, status.toUpperCase());
        }
        // 前端只传 name：updated / name / size
        if ("name".equals(sort)) {
            q.orderByAsc(Document::getTitle);
        } else if ("size".equals(sort)) {
            q.orderByDesc(Document::getSizeBytes);
        } else {
            q.orderByDesc(Document::getUpdatedAt);
        }

        int safeSize = Math.max(1, Math.min(size, 100));
        int safePage = Math.max(1, page);

        var result = page(new com.baomidou.mybatisplus.extension.plugins.pagination.Page<>(safePage, safeSize), q);

        List<DocumentVO> records = result.getRecords().stream().map(this::toVO).toList();
        return new PageSlice(records, result.getTotal(), safePage, safeSize);
    }

    @Override
    public List<DocumentVO> recent(Long userId, int limit) {
        List<Document> list = list(Wrappers.<Document>lambdaQuery()
                .eq(Document::getUserId, userId)
                .orderByDesc(Document::getUpdatedAt)
                .last("limit " + Math.max(1, Math.min(limit, 20))));
        return list.stream().map(this::toVO).toList();
    }

    @Override
    public DocumentVO get(Long userId, Long id) {
        Document d = getById(id);
        if (d == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "文档不存在");
        }
        if (!userId.equals(d.getUserId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权访问该文档");
        }
        return toVO(d);
    }

    @Override
    public ResponseEntity<Resource> raw(Long userId, Long id) {
        Document d = getById(id);
        if (d == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "文档不存在");
        }
        if (!userId.equals(d.getUserId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权访问该文档");
        }
        String key = d.getStorageKey();
        if (key == null || key.isBlank()) {
            throw new BizException(ErrorCode.NOT_FOUND, "这份文档没有原始文件");
        }

        Path path = storage.resolve(key);
        if (!Files.isReadable(path)) {
            throw new BizException(ErrorCode.NOT_FOUND, "原始文件已丢失，请重新上传");
        }

        String format = formatOf(key);
        long size;
        try {
            size = Files.size(path);
        } catch (IOException e) {
            throw new BizException(ErrorCode.NOT_FOUND, "读取原始文件失败：" + e.getMessage());
        }

        return ResponseEntity.ok()
                .contentType(mediaTypeOf(format))
                .contentLength(size)
                // 文件名用 id + 扩展名，避开中文文件名的 RFC 5987 编码问题；
                // 前端一律走 blob URL，用户看不到这个头
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + id + "." + format + "\"")
                .header(HttpHeaders.CACHE_CONTROL, "private, max-age=3600")
                .body(new FileSystemResource(path));
    }

    /** 从存储 key 反推扩展名，比 docType 准：doc 和 docx 都归 DOCX */
    private String formatOf(String storageKey) {
        if (storageKey == null || !storageKey.contains(".")) {
            return "bin";
        }
        return storageKey.substring(storageKey.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
    }

    private MediaType mediaTypeOf(String format) {
        return switch (format == null ? "" : format) {
            case "pdf" -> MediaType.APPLICATION_PDF;
            case "docx" -> MediaType.parseMediaType(
                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document");
            case "doc" -> MediaType.parseMediaType("application/msword");
            case "md", "markdown" -> MediaType.parseMediaType("text/markdown;charset=UTF-8");
            case "txt" -> MediaType.parseMediaType("text/plain;charset=UTF-8");
            case "png" -> MediaType.IMAGE_PNG;
            case "jpg", "jpeg" -> MediaType.IMAGE_JPEG;
            case "webp" -> MediaType.parseMediaType("image/webp");
            case "mp3" -> MediaType.parseMediaType("audio/mpeg");
            case "wav" -> MediaType.parseMediaType("audio/wav");
            case "m4a" -> MediaType.parseMediaType("audio/mp4");
            default -> MediaType.APPLICATION_OCTET_STREAM;
        };
    }

    private DocumentVO toVO(Document d) {
        DocumentVO vo = new DocumentVO();
        vo.setId(d.getId());
        vo.setTitle(d.getTitle());
        vo.setType(d.getDocType());
        vo.setFormat(formatOf(d.getStorageKey()));
        vo.setStatus(d.getStatus());
        vo.setProgress(d.getProgress());
        vo.setPageCount(d.getPageCount());
        vo.setDurationSec(d.getDurationSec());
        vo.setSizeBytes(d.getSizeBytes());
        vo.setChunkCount(d.getChunkCount());
        vo.setUpdatedAt(d.getUpdatedAt());
        vo.setErrorMessage(d.getErrorMessage());
        return vo;
    }
}
