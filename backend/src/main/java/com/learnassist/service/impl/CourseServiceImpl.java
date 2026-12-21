package com.learnassist.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.learnassist.common.exception.BizException;
import com.learnassist.common.exception.ErrorCode;
import com.learnassist.mapper.ConversationMapper;
import com.learnassist.mapper.CourseMapper;
import com.learnassist.mapper.DocumentMapper;
import com.learnassist.mapper.ReviewItemMapper;
import com.learnassist.mapper.ReviewQuestionMapper;
import com.learnassist.model.entity.Conversation;
import com.learnassist.model.entity.Course;
import com.learnassist.model.entity.Document;
import com.learnassist.model.entity.ReviewItem;
import com.learnassist.model.entity.ReviewQuestion;
import com.learnassist.service.CourseService;
import com.learnassist.support.ai.generate.QuestionTypes;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 课程实装：资料组 + 对话组 + 题库。
 *
 * <p>资料/对话/复习项的归属都直接存在各自表的 course_id；课程接口只做归属维护与统计聚合。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CourseServiceImpl implements CourseService {

    private final CourseMapper courseMapper;
    private final DocumentMapper documentMapper;
    private final ConversationMapper conversationMapper;
    private final ReviewItemMapper reviewItemMapper;
    private final ReviewQuestionMapper reviewQuestionMapper;

    @Override
    public List<Map<String, Object>> list(Long userId) {
        List<Course> courses = courseMapper.selectList(Wrappers.<Course>lambdaQuery()
                .eq(Course::getUserId, userId)
                .orderByAsc(Course::getCreatedAt)
                .orderByAsc(Course::getId));
        if (courses.isEmpty()) {
            return List.of();
        }
        Snapshot s = snapshot(userId);
        List<Map<String, Object>> out = new ArrayList<>(courses.size());
        for (Course c : courses) {
            out.add(card(c, s));
        }
        return out;
    }

    @Override
    public Map<String, Object> detail(Long userId, Long courseId) {
        Course course = getOwned(userId, courseId);
        Snapshot s = snapshot(userId);

        Map<String, Object> out = card(course, s);

        // 资料组
        List<Document> docs = s.docs.stream()
                .filter(d -> courseId.equals(d.getCourseId()))
                .sorted((a, b) -> Long.compare(b.getId(), a.getId()))
                .toList();
        List<Map<String, Object>> docList = new ArrayList<>();
        for (Document d : docs) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", d.getId());
            m.put("title", d.getTitle());
            m.put("docType", d.getDocType());
            m.put("status", d.getStatus());
            m.put("chunkCount", d.getChunkCount());
            m.put("updatedAt", iso(d.getUpdatedAt()));
            docList.add(m);
        }
        out.put("documents", docList);

        // 对话组
        List<Conversation> convs = s.convs.stream()
                .filter(c -> courseId.equals(c.getCourseId()))
                .sorted((a, b) -> Long.compare(b.getId(), a.getId()))
                .toList();
        List<Map<String, Object>> convList = new ArrayList<>();
        for (Conversation c : convs) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", c.getId());
            m.put("title", c.getTitle());
            m.put("messageCount", c.getMessageCount() == null ? 0 : c.getMessageCount());
            m.put("sourceDocTitle", c.getSourceDocumentId() == null ? null
                    : s.docTitleById.get(c.getSourceDocumentId()));
            m.put("updatedAt", iso(c.getUpdatedAt()));
            convList.add(m);
        }
        out.put("conversations", convList);

        // 题库（课程的复习项）
        List<ReviewItem> items = s.items.stream()
                .filter(i -> courseId.equals(i.getCourseId()))
                .sorted((a, b) -> {
                    int m = Integer.compare(a.getMastery() == null ? 0 : a.getMastery(),
                            b.getMastery() == null ? 0 : b.getMastery());
                    return m != 0 ? m : Long.compare(a.getId(), b.getId());
                })
                .toList();
        List<Map<String, Object>> itemList = new ArrayList<>();
        for (ReviewItem it : items) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", it.getId());
            m.put("name", it.getName());
            m.put("subject", it.getSubject());
            m.put("mastery", it.getMastery());
            m.put("reviewCount", it.getReviewCount());
            m.put("dueLabel", iso(it.getDueAt()));
            m.put("documentId", it.getDocumentId());
            m.put("documentTitle", it.getDocumentId() == null ? null : s.docTitleById.get(it.getDocumentId()));
            m.put("chunkId", it.getChunkId());
            m.put("questionReady", s.readyItemIds.contains(it.getId()));
            ReviewQuestion lq = s.latestQuestionByItem.get(it.getId());
            String qt = lq == null ? null : QuestionTypes.normalize(lq.getType());
            m.put("questionType", qt == null || !QuestionTypes.BANK_TYPES.contains(qt) ? QuestionTypes.SINGLE : qt);
            itemList.add(m);
        }
        out.put("reviewItems", itemList);

        // 候选：还没归入这门课的资料 / 对话，方便直接添加
        List<Map<String, Object>> candDocs = new ArrayList<>();
        for (Document d : s.docs) {
            if (courseId.equals(d.getCourseId())) {
                continue;
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", d.getId());
            m.put("title", d.getTitle());
            m.put("docType", d.getDocType());
            m.put("status", d.getStatus());
            m.put("courseId", d.getCourseId());
            candDocs.add(m);
        }
        List<Map<String, Object>> candConvs = new ArrayList<>();
        for (Conversation c : s.convs) {
            if (courseId.equals(c.getCourseId())) {
                continue;
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", c.getId());
            m.put("title", c.getTitle());
            m.put("messageCount", c.getMessageCount() == null ? 0 : c.getMessageCount());
            m.put("updatedAt", iso(c.getUpdatedAt()));
            candConvs.add(m);
        }
        Map<String, Object> candidates = new LinkedHashMap<>();
        candidates.put("documents", candDocs);
        candidates.put("conversations", candConvs);
        out.put("candidates", candidates);
        return out;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(Long userId, String name, String color) {
        String nm = normalizeName(name);
        Long dup = courseMapper.selectCount(Wrappers.<Course>lambdaQuery()
                .eq(Course::getUserId, userId).eq(Course::getName, nm));
        if (dup != null && dup > 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "已有同名课程「" + nm + "」");
        }
        Course c = new Course();
        c.setUserId(userId);
        c.setName(nm);
        c.setColor(color == null || color.isBlank() ? null : color.trim());
        c.setDocCount(0);
        c.setCreatedAt(OffsetDateTime.now());
        courseMapper.insert(c);
        log.info("课程已创建 #{} 名称={}", c.getId(), nm);
        return detail(userId, c.getId());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> update(Long userId, Long courseId, String name, String color) {
        Course course = getOwned(userId, courseId);
        Course patch = new Course();
        patch.setId(courseId);
        if (name != null) {
            String nm = normalizeName(name);
            Long dup = courseMapper.selectCount(Wrappers.<Course>lambdaQuery()
                    .eq(Course::getUserId, userId).eq(Course::getName, nm).ne(Course::getId, courseId));
            if (dup != null && dup > 0) {
                throw new BizException(ErrorCode.PARAM_INVALID, "已有同名课程「" + nm + "」");
            }
            course.setName(nm);
            patch.setName(nm);
        }
        if (color != null) {
            course.setColor(color.isBlank() ? null : color.trim());
            patch.setColor(course.getColor());
        }
        courseMapper.updateById(patch);
        return detail(userId, courseId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void remove(Long userId, Long courseId) {
        getOwned(userId, courseId);
        // 只解除归属，不删资料/对话/题库：学生进度与资料都保留，变成「未归课程」
        documentMapper.update(null, Wrappers.<Document>lambdaUpdate()
                .eq(Document::getUserId, userId).eq(Document::getCourseId, courseId)
                .set(Document::getCourseId, null));
        conversationMapper.update(null, Wrappers.<Conversation>lambdaUpdate()
                .eq(Conversation::getUserId, userId).eq(Conversation::getCourseId, courseId)
                .set(Conversation::getCourseId, null));
        reviewItemMapper.update(null, Wrappers.<ReviewItem>lambdaUpdate()
                .eq(ReviewItem::getUserId, userId).eq(ReviewItem::getCourseId, courseId)
                .set(ReviewItem::getCourseId, null));
        courseMapper.deleteById(courseId);
        log.info("课程已删除 #{}（资料/对话/题库转为未归课程）", courseId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void attachDocument(Long userId, Long courseId, Long documentId) {
        getOwned(userId, courseId);
        Document doc = documentMapper.selectById(documentId);
        if (doc == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "文档不存在");
        }
        if (!userId.equals(doc.getUserId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权操作这份文档");
        }
        documentMapper.update(null, Wrappers.<Document>lambdaUpdate()
                .eq(Document::getId, documentId).set(Document::getCourseId, courseId));
        // 文档已有的复习项一起归入这门课程（题库跟着资料走）
        reviewItemMapper.update(null, Wrappers.<ReviewItem>lambdaUpdate()
                .eq(ReviewItem::getUserId, userId).eq(ReviewItem::getDocumentId, documentId)
                .set(ReviewItem::getCourseId, courseId));
        refreshDocCount(userId, courseId);
        log.info("课程 #{} 加入资料 #{}《{}》", courseId, documentId, doc.getTitle());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void detachDocument(Long userId, Long courseId, Long documentId) {
        getOwned(userId, courseId);
        Document doc = documentMapper.selectById(documentId);
        if (doc == null || !userId.equals(doc.getUserId())) {
            return;
        }
        documentMapper.update(null, Wrappers.<Document>lambdaUpdate()
                .eq(Document::getId, documentId).eq(Document::getCourseId, courseId)
                .set(Document::getCourseId, null));
        reviewItemMapper.update(null, Wrappers.<ReviewItem>lambdaUpdate()
                .eq(ReviewItem::getUserId, userId).eq(ReviewItem::getCourseId, courseId)
                .eq(ReviewItem::getDocumentId, documentId)
                .set(ReviewItem::getCourseId, null));
        refreshDocCount(userId, courseId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void attachConversation(Long userId, Long courseId, Long conversationId) {
        getOwned(userId, courseId);
        Conversation conv = conversationMapper.selectById(conversationId);
        if (conv == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "对话不存在");
        }
        if (!userId.equals(conv.getUserId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权操作这段对话");
        }
        conversationMapper.update(null, Wrappers.<Conversation>lambdaUpdate()
                .eq(Conversation::getId, conversationId).set(Conversation::getCourseId, courseId));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void detachConversation(Long userId, Long courseId, Long conversationId) {
        getOwned(userId, courseId);
        conversationMapper.update(null, Wrappers.<Conversation>lambdaUpdate()
                .eq(Conversation::getId, conversationId).eq(Conversation::getUserId, userId)
                .eq(Conversation::getCourseId, courseId).set(Conversation::getCourseId, null));
    }

    @Override
    public Course getOwned(Long userId, Long courseId) {
        Course course = courseId == null ? null : courseMapper.selectById(courseId);
        if (course == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "课程不存在");
        }
        if (!userId.equals(course.getUserId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权操作这门课程");
        }
        return course;
    }

    /* ==================== 内部 ==================== */

    private static final class Snapshot {
        List<Document> docs = List.of();
        List<Conversation> convs = List.of();
        List<ReviewItem> items = List.of();
        Map<Long, String> docTitleById = Map.of();
        Set<Long> readyItemIds = new HashSet<>();
        Map<Long, ReviewQuestion> latestQuestionByItem = new HashMap<>();
    }

    private Snapshot snapshot(Long userId) {
        Snapshot s = new Snapshot();
        s.docs = documentMapper.selectList(Wrappers.<Document>lambdaQuery()
                .eq(Document::getUserId, userId).orderByDesc(Document::getId));
        s.convs = conversationMapper.selectList(Wrappers.<Conversation>lambdaQuery()
                .eq(Conversation::getUserId, userId).orderByDesc(Conversation::getId));
        s.items = reviewItemMapper.selectList(Wrappers.<ReviewItem>lambdaQuery()
                .eq(ReviewItem::getUserId, userId).orderByAsc(ReviewItem::getId));
        s.docTitleById = s.docs.stream().collect(Collectors.toMap(
                Document::getId, d -> d.getTitle() == null ? "" : d.getTitle(), (a, b) -> a));
        List<Long> ids = s.items.stream().map(ReviewItem::getId).toList();
        if (!ids.isEmpty()) {
            List<ReviewQuestion> qs = reviewQuestionMapper.selectList(Wrappers.<ReviewQuestion>lambdaQuery()
                    .in(ReviewQuestion::getReviewItemId, ids)
                    .orderByDesc(ReviewQuestion::getId));
            for (ReviewQuestion q : qs) {
                s.latestQuestionByItem.putIfAbsent(q.getReviewItemId(), q);
                if ("GENERATED".equalsIgnoreCase(q.getOrigin())) {
                    s.readyItemIds.add(q.getReviewItemId());
                }
            }
        }
        return s;
    }

    private Map<String, Object> card(Course c, Snapshot s) {
        Long id = c.getId();
        List<Document> docs = s.docs.stream().filter(d -> id.equals(d.getCourseId())).toList();
        long convCount = s.convs.stream().filter(x -> id.equals(x.getCourseId())).count();
        List<ReviewItem> items = s.items.stream().filter(i -> id.equals(i.getCourseId())).toList();
        OffsetDateTime now = OffsetDateTime.now();
        long due = items.stream().filter(i -> i.getDueAt() == null || !i.getDueAt().isAfter(now)).count();
        long ready = items.stream().filter(i -> s.readyItemIds.contains(i.getId())).count();
        int avg = items.isEmpty() ? 0 : (int) Math.round(items.stream()
                .mapToInt(i -> i.getMastery() == null ? 0 : i.getMastery()).average().orElse(0));

        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("name", c.getName());
        m.put("color", c.getColor());
        m.put("docCount", docs.size());
        m.put("conversationCount", (int) convCount);
        m.put("itemCount", items.size());
        m.put("questionReadyCount", (int) ready);
        m.put("dueCount", (int) due);
        m.put("masteryAvg", avg);
        m.put("createdAt", iso(c.getCreatedAt()));
        return m;
    }

    private void refreshDocCount(Long userId, Long courseId) {
        Long cnt = documentMapper.selectCount(Wrappers.<Document>lambdaQuery()
                .eq(Document::getUserId, userId).eq(Document::getCourseId, courseId));
        Course patch = new Course();
        patch.setId(courseId);
        patch.setDocCount(cnt == null ? 0 : cnt.intValue());
        courseMapper.updateById(patch);
    }

    private String normalizeName(String name) {
        String nm = name == null ? "" : name.trim();
        if (nm.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "课程名称不能为空");
        }
        if (nm.length() > 60) {
            throw new BizException(ErrorCode.PARAM_INVALID, "课程名称不超过 60 个字");
        }
        return nm;
    }

    private String iso(OffsetDateTime t) {
        return t == null ? null : t.toString();
    }
}
