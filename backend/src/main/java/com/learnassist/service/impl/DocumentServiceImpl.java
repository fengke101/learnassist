package com.learnassist.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.learnassist.common.exception.BizException;
import com.learnassist.common.exception.ErrorCode;
import com.learnassist.mapper.DocumentMapper;
import com.learnassist.model.entity.Document;
import com.learnassist.model.vo.DocumentVO;
import com.learnassist.service.DocumentService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class DocumentServiceImpl extends ServiceImpl<DocumentMapper, Document>
        implements DocumentService {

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

    private DocumentVO toVO(Document d) {
        DocumentVO vo = new DocumentVO();
        vo.setId(d.getId());
        vo.setTitle(d.getTitle());
        vo.setType(d.getDocType());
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
