package com.learnassist.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.learnassist.common.exception.BizException;
import com.learnassist.common.exception.ErrorCode;
import com.learnassist.mapper.AiArtifactMapper;
import com.learnassist.model.entity.AiArtifact;
import com.learnassist.model.vo.ArtifactVO;
import com.learnassist.service.ArtifactService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class AiArtifactServiceImpl implements ArtifactService {

    private final AiArtifactMapper mapper;

    @Override
    public AiArtifact save(Long userId, Long conversationId, String kind, String title, String format, String content) {
        AiArtifact a = new AiArtifact();
        a.setUserId(userId);
        a.setConversationId(conversationId);
        a.setKind(kind);
        a.setTitle(title);
        a.setFormat(format);
        a.setContent(content);
        a.setCreatedAt(OffsetDateTime.now());
        mapper.insert(a);
        log.info("AI 产物已保存 #{} kind={} title={}（{} 字符）",
                a.getId(), kind, title, content == null ? 0 : content.length());
        return a;
    }

    @Override
    public void attachToMessage(List<Long> artifactIds, Long messageId) {
        if (artifactIds == null || artifactIds.isEmpty() || messageId == null) {
            return;
        }
        for (Long id : artifactIds) {
            if (id == null) {
                continue;
            }
            AiArtifact patch = new AiArtifact();
            patch.setId(id);
            patch.setMessageId(messageId);
            mapper.updateById(patch);
        }
    }

    @Override
    public List<ArtifactVO> listByMessage(Long messageId) {
        if (messageId == null) {
            return List.of();
        }
        return listByMessages(List.of(messageId)).getOrDefault(messageId, List.of());
    }

    @Override
    public Map<Long, List<ArtifactVO>> listByMessages(Collection<Long> messageIds) {
        if (messageIds == null || messageIds.isEmpty()) {
            return Map.of();
        }
        List<AiArtifact> rows = mapper.selectList(Wrappers.<AiArtifact>lambdaQuery()
                .in(AiArtifact::getMessageId, messageIds)
                .orderByAsc(AiArtifact::getId));
        Map<Long, List<ArtifactVO>> grouped = new LinkedHashMap<>();
        for (AiArtifact a : rows) {
            if (a.getMessageId() == null) {
                continue;
            }
            grouped.computeIfAbsent(a.getMessageId(), k -> new ArrayList<>()).add(toVO(a));
        }
        return grouped;
    }

    @Override
    public ArtifactVO detail(Long userId, Long id) {
        AiArtifact a = requireOwned(userId, id);
        ArtifactVO vo = toVO(a);
        vo.setContent(a.getContent());
        return vo;
    }

    @Override
    public AiArtifact requireOwned(Long userId, Long id) {
        AiArtifact a = id == null ? null : mapper.selectById(id);
        if (a == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "文件不存在或已被删除");
        }
        if (!userId.equals(a.getUserId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权访问该文件");
        }
        return a;
    }

    private ArtifactVO toVO(AiArtifact a) {
        ArtifactVO vo = new ArtifactVO();
        vo.setId(a.getId());
        vo.setTitle(a.getTitle());
        vo.setKind(a.getKind());
        vo.setFormat(a.getFormat());
        vo.setMessageId(a.getMessageId());
        vo.setCreatedAt(a.getCreatedAt());
        return vo;
    }
}
