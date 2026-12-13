package com.learnassist.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.learnassist.mapper.ConversationMapper;
import com.learnassist.mapper.DocumentMapper;
import com.learnassist.mapper.LlmPresetItemMapper;
import com.learnassist.mapper.LlmPresetMapper;
import com.learnassist.mapper.MessageMapper;
import com.learnassist.mapper.ReviewItemMapper;
import com.learnassist.model.entity.Conversation;
import com.learnassist.model.entity.Document;
import com.learnassist.model.entity.LlmPreset;
import com.learnassist.model.entity.LlmPresetItem;
import com.learnassist.model.entity.Message;
import com.learnassist.model.entity.ReviewItem;
import com.learnassist.service.DataExportService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 导出实现。全部按当前登录用户过滤，绝不跨用户取数。
 *
 * <p>排序固定（文档按创建时间、消息按会话+时间），导出的 JSON 才有稳定的 diff，
 * 用户隔一周再导一次能直接比对。
 */
@Service
@RequiredArgsConstructor
public class DataExportServiceImpl implements DataExportService {

    /** 导出格式标识，将来做导入时据此校验版本 */
    private static final String FORMAT = "learnassist.data/v1";

    private final DocumentMapper documentMapper;
    private final ConversationMapper conversationMapper;
    private final MessageMapper messageMapper;
    private final ReviewItemMapper reviewItemMapper;
    private final LlmPresetMapper presetMapper;
    private final LlmPresetItemMapper presetItemMapper;

    @Override
    public Map<String, Object> summary(Long userId) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("documents", documentMapper.selectCount(Wrappers.<Document>lambdaQuery()
                .eq(Document::getUserId, userId)));
        out.put("conversations", conversationMapper.selectCount(Wrappers.<Conversation>lambdaQuery()
                .eq(Conversation::getUserId, userId)));
        out.put("messages", countMessages(userId));
        out.put("reviewItems", reviewItemMapper.selectCount(Wrappers.<ReviewItem>lambdaQuery()
                .eq(ReviewItem::getUserId, userId)));
        out.put("presets", presetMapper.selectCount(Wrappers.<LlmPreset>lambdaQuery()
                .eq(LlmPreset::getUserId, userId)));
        return out;
    }

    @Override
    public Map<String, Object> export(Long userId) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("format", FORMAT);
        out.put("exportedAt", OffsetDateTime.now().toString());
        out.put("summary", summary(userId));
        out.put("documents", exportDocuments(userId));
        out.put("conversations", exportConversations(userId));
        out.put("messages", exportMessages(userId));
        out.put("reviewItems", exportReviewItems(userId));
        out.put("presets", exportPresets(userId));
        return out;
    }

    /* ==================== 各表 ==================== */

    /** 文档元信息。storageKey 之类的内部路径不导出，用户拿它没用 */
    private List<Map<String, Object>> exportDocuments(Long userId) {
        List<Document> docs = documentMapper.selectList(Wrappers.<Document>lambdaQuery()
                .eq(Document::getUserId, userId)
                .orderByAsc(Document::getCreatedAt));

        return docs.stream().map(d -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", d.getId());
            m.put("title", d.getTitle());
            m.put("docType", d.getDocType());
            m.put("status", d.getStatus());
            m.put("courseId", d.getCourseId());
            m.put("pageCount", d.getPageCount());
            m.put("durationSec", d.getDurationSec());
            m.put("sizeBytes", d.getSizeBytes());
            m.put("chunkCount", d.getChunkCount());
            m.put("createdAt", str(d.getCreatedAt()));
            return m;
        }).toList();
    }

    private List<Map<String, Object>> exportConversations(Long userId) {
        List<Conversation> list = conversationMapper.selectList(Wrappers.<Conversation>lambdaQuery()
                .eq(Conversation::getUserId, userId)
                .orderByAsc(Conversation::getCreatedAt));

        return list.stream().map(c -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", c.getId());
            m.put("title", c.getTitle());
            m.put("sourceDocumentId", c.getSourceDocumentId());
            m.put("messageCount", c.getMessageCount());
            m.put("createdAt", str(c.getCreatedAt()));
            return m;
        }).toList();
    }

    private List<Map<String, Object>> exportMessages(Long userId) {
        List<Message> list = messageMapper.selectList(Wrappers.<Message>lambdaQuery()
                .inSql(Message::getConversationId, "select id from conversation where user_id = " + userId)
                .orderByAsc(Message::getConversationId)
                .orderByAsc(Message::getCreatedAt));

        return list.stream().map(msg -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("conversationId", msg.getConversationId());
            m.put("role", msg.getRole());
            m.put("content", msg.getContent());
            m.put("helpLevel", msg.getHelpLevel());
            m.put("createdAt", str(msg.getCreatedAt()));
            return m;
        }).toList();
    }

    private List<Map<String, Object>> exportReviewItems(Long userId) {
        List<ReviewItem> list = reviewItemMapper.selectList(Wrappers.<ReviewItem>lambdaQuery()
                .eq(ReviewItem::getUserId, userId)
                .orderByAsc(ReviewItem::getCreatedAt));

        return list.stream().map(r -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", r.getName());
            m.put("subject", r.getSubject());
            m.put("documentId", r.getDocumentId());
            m.put("mastery", r.getMastery());
            m.put("reviewCount", r.getReviewCount());
            m.put("dueAt", str(r.getDueAt()));
            m.put("lastReviewedAt", str(r.getLastReviewedAt()));
            return m;
        }).toList();
    }

    /** 人设包连同它绑定的采样参数一起导出，换台机器能原样还原一个人的说话风格 */
    private List<Map<String, Object>> exportPresets(Long userId) {
        List<LlmPreset> presets = presetMapper.selectList(Wrappers.<LlmPreset>lambdaQuery()
                .eq(LlmPreset::getUserId, userId)
                .orderByAsc(LlmPreset::getId));
        if (presets.isEmpty()) {
            return List.of();
        }

        List<Long> ids = presets.stream().map(LlmPreset::getId).toList();
        List<LlmPresetItem> items = presetItemMapper.selectList(Wrappers.<LlmPresetItem>lambdaQuery()
                .in(LlmPresetItem::getPresetId, ids));

        Map<Long, Map<String, String>> paramsByPreset = new LinkedHashMap<>();
        for (LlmPresetItem item : items) {
            paramsByPreset.computeIfAbsent(item.getPresetId(), k -> new LinkedHashMap<>())
                    .put(item.getParamCode(), item.getValueText());
        }

        List<Map<String, Object>> out = new ArrayList<>();
        for (LlmPreset p : presets) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("code", p.getCode());
            m.put("name", p.getName());
            m.put("description", p.getDescription());
            m.put("scope", p.getScope());
            m.put("helpLevel", p.getDefaultHelpLevel());
            m.put("prompt", p.getPrompt());
            m.put("author", p.getAuthor());
            m.put("version", p.getVersion());
            m.put("tags", p.getTags());
            m.put("params", paramsByPreset.getOrDefault(p.getId(), Map.of()));
            out.add(m);
        }
        return out;
    }

    /* ==================== 内部 ==================== */

    private Long countMessages(Long userId) {
        return messageMapper.selectCount(Wrappers.<Message>lambdaQuery()
                .inSql(Message::getConversationId, "select id from conversation where user_id = " + userId));
    }

    private String str(OffsetDateTime t) {
        return t == null ? null : t.toString();
    }
}
