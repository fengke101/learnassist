package com.learnassist.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.learnassist.mapper.DocumentFavoriteMapper;
import com.learnassist.model.entity.DocumentFavorite;
import com.learnassist.model.vo.DocumentVO;
import com.learnassist.service.DocumentFavoriteService;
import com.learnassist.service.DocumentService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentFavoriteServiceImpl extends ServiceImpl<DocumentFavoriteMapper, DocumentFavorite>
        implements DocumentFavoriteService {

    private final DocumentService documentService;

    @Override
    public void favorite(Long userId, Long documentId) {
        // 只能收藏自己的文档：顺带走一次归属校验，把「不存在 / 无权访问」挡在写库之前
        documentService.get(userId, documentId);

        boolean exists = count(Wrappers.<DocumentFavorite>lambdaQuery()
                .eq(DocumentFavorite::getUserId, userId)
                .eq(DocumentFavorite::getDocumentId, documentId)) > 0;
        if (exists) {
            return;
        }

        DocumentFavorite fav = new DocumentFavorite();
        fav.setUserId(userId);
        fav.setDocumentId(documentId);
        try {
            save(fav);
        } catch (DuplicateKeyException e) {
            // 连点两次时两边都可能判空通过，唯一约束兜底，结果仍是「已收藏」
            log.debug("重复收藏，忽略: user={} doc={}", userId, documentId);
        }
    }

    @Override
    public void unfavorite(Long userId, Long documentId) {
        remove(Wrappers.<DocumentFavorite>lambdaQuery()
                .eq(DocumentFavorite::getUserId, userId)
                .eq(DocumentFavorite::getDocumentId, documentId));
    }

    @Override
    public List<DocumentVO> favorites(Long userId) {
        // 先取收藏顺序，再一次性取文档：文档字段要现取，不能存快照
        List<Long> documentIds = list(Wrappers.<DocumentFavorite>lambdaQuery()
                .select(DocumentFavorite::getDocumentId)
                .eq(DocumentFavorite::getUserId, userId)
                .orderByDesc(DocumentFavorite::getCreatedAt)
                // 同一批 now() 时间戳相同，用 id 兜底保证顺序稳定
                .orderByDesc(DocumentFavorite::getId))
                .stream()
                .map(DocumentFavorite::getDocumentId)
                .toList();

        return documentService.listByIdsInOrder(userId, documentIds);
    }
}
