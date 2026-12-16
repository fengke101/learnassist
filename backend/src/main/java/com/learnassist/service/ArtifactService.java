package com.learnassist.service;

import com.learnassist.model.entity.AiArtifact;
import com.learnassist.model.vo.ArtifactVO;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/** AI 生成的学习产物（ai_artifact）。 */
public interface ArtifactService {

    /** 保存一份产物（工具调用时用） */
    AiArtifact save(Long userId, Long conversationId, String kind, String title, String format, String content);

    /** 助手消息落库后，把本轮产物挂到这条消息上 */
    void attachToMessage(List<Long> artifactIds, Long messageId);

    /** 一条消息的全部产物（不回带正文） */
    List<ArtifactVO> listByMessage(Long messageId);

    /** 多条消息的产物，按 messageId 分组 */
    Map<Long, List<ArtifactVO>> listByMessages(Collection<Long> messageIds);

    /** 详情（含正文），校验归属 */
    ArtifactVO detail(Long userId, Long id);

    /** 下载用：校验归属并返回实体（含正文） */
    AiArtifact requireOwned(Long userId, Long id);
}
