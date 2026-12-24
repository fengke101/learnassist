package com.learnassist.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.learnassist.common.exception.BizException;
import com.learnassist.common.exception.ErrorCode;
import com.learnassist.mapper.CourseMapper;
import com.learnassist.mapper.DocumentChunkMapper;
import com.learnassist.mapper.DocumentMapper;
import com.learnassist.mapper.HelpEventMapper;
import com.learnassist.mapper.ReviewAnswerMapper;
import com.learnassist.mapper.ReviewItemMapper;
import com.learnassist.mapper.ReviewOptionMapper;
import com.learnassist.mapper.ReviewQuestionMapper;
import com.learnassist.mapper.ReviewSessionMapper;
import com.learnassist.model.entity.Course;
import com.learnassist.model.entity.Document;
import com.learnassist.model.entity.DocumentChunk;
import com.learnassist.model.entity.HelpEvent;
import com.learnassist.model.entity.ReviewAnswer;
import com.learnassist.model.entity.ReviewItem;
import com.learnassist.model.entity.ReviewOption;
import com.learnassist.model.entity.ReviewQuestion;
import com.learnassist.model.entity.ReviewSession;
import com.learnassist.service.ReviewService;
import com.learnassist.support.ai.generate.QuestionGenerator;
import com.learnassist.support.ai.generate.QuestionTypes;
import com.learnassist.support.ai.generate.SubjectiveGrader;
import com.learnassist.support.llm.ChatEndpointProvider;
import com.learnassist.support.llm.ResolvedEndpoint;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 复习（按课程）：
 * <ul>
 *   <li>队列里每个知识点都带来源（所属课程、来源资料），不再是无来源的孤立条目；</li>
 *   <li>题目优先使用模型按资料生成的题（origin=GENERATED）；早期演示固定题（origin=SEED）
 *       在有模型时会被按关联知识块重新生成替代，只有生成失败才退回旧题兜底；</li>
 *   <li>「按课程生成复习题」从课程的已解析资料里抽知识块，让模型出题并写进课程题库。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReviewServiceImpl implements ReviewService {

    private static final String ORIGIN_GENERATED = "GENERATED";
    private static final int MAX_GENERATE = 8;

    private final ReviewItemMapper itemMapper;
    private final ReviewQuestionMapper questionMapper;
    private final ReviewOptionMapper optionMapper;
    private final ReviewSessionMapper sessionMapper;
    private final ReviewAnswerMapper answerMapper;
    private final HelpEventMapper helpEventMapper;
    private final DocumentChunkMapper chunkMapper;
    private final DocumentMapper documentMapper;
    private final CourseMapper courseMapper;
    private final ChatEndpointProvider endpointProvider;
    private final QuestionGenerator questionGenerator;
    private final SubjectiveGrader subjectiveGrader;

    /* ==================== 队列 ==================== */

    @Override
    public List<Map<String, Object>> queue(Long userId, String sort, Long courseId) {
        if (courseId != null && courseId > 0) {
            Course course = courseMapper.selectById(courseId);
            if (course == null || !userId.equals(course.getUserId())) {
                throw new BizException(ErrorCode.NOT_FOUND, "课程不存在");
            }
        }
        var q = Wrappers.<ReviewItem>lambdaQuery().eq(ReviewItem::getUserId, userId);
        if (courseId != null) {
            if (courseId == 0L) {
                q.isNull(ReviewItem::getCourseId);
            } else {
                q.eq(ReviewItem::getCourseId, courseId);
            }
        }
        if ("interval".equals(sort)) {
            q.orderByAsc(ReviewItem::getReviewCount).orderByAsc(ReviewItem::getId);
        } else if ("subject".equals(sort)) {
            q.orderByAsc(ReviewItem::getSubject).orderByAsc(ReviewItem::getId);
        } else {
            q.orderByAsc(ReviewItem::getMastery).orderByAsc(ReviewItem::getId);
        }
        List<ReviewItem> items = itemMapper.selectList(q);
        if (items.isEmpty()) {
            return List.of();
        }

        Map<Long, String> courseNames = courseMapper.selectList(Wrappers.<Course>lambdaQuery()
                        .eq(Course::getUserId, userId)).stream()
                .collect(Collectors.toMap(Course::getId, Course::getName, (a, b) -> a));
        Set<Long> docIds = items.stream().map(ReviewItem::getDocumentId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, String> docTitles = docIds.isEmpty() ? Map.of()
                : documentMapper.selectBatchIds(docIds).stream()
                .collect(Collectors.toMap(Document::getId, d -> d.getTitle() == null ? "" : d.getTitle(), (a, b) -> a));

        List<Long> itemIds = items.stream().map(ReviewItem::getId).toList();
        // 每个知识点最新一道题（用于显示题型）& 是否已有模型生成的题
        List<ReviewQuestion> qs = questionMapper.selectList(Wrappers.<ReviewQuestion>lambdaQuery()
                .in(ReviewQuestion::getReviewItemId, itemIds)
                .orderByDesc(ReviewQuestion::getId));
        Map<Long, ReviewQuestion> latestQ = new HashMap<>();
        Set<Long> ready = new HashSet<>();
        for (ReviewQuestion one : qs) {
            latestQ.putIfAbsent(one.getReviewItemId(), one);
            if (ORIGIN_GENERATED.equalsIgnoreCase(one.getOrigin())) {
                ready.add(one.getReviewItemId());
            }
        }
        OffsetDateTime now = OffsetDateTime.now();

        List<Map<String, Object>> out = new ArrayList<>(items.size());
        for (ReviewItem it : items) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", it.getId());
            m.put("name", it.getName());
            m.put("subject", it.getSubject());
            m.put("reviewCount", it.getReviewCount());
            m.put("mastery", it.getMastery());
            m.put("dueLabel", iso(it.getDueAt()));
            m.put("dueNow", it.getDueAt() == null || !it.getDueAt().isAfter(now));
            m.put("courseId", it.getCourseId());
            m.put("courseName", it.getCourseId() == null ? null : courseNames.get(it.getCourseId()));
            m.put("documentId", it.getDocumentId());
            m.put("documentTitle", it.getDocumentId() == null ? null : docTitles.get(it.getDocumentId()));
            m.put("chunkId", it.getChunkId());
            m.put("questionReady", ready.contains(it.getId()));
            ReviewQuestion lq = latestQ.get(it.getId());
            m.put("questionType", lq == null ? null : normalizeBankType(lq.getType()));
            out.add(m);
        }
        return out;
    }

    /* ==================== 取题 / 换一题 ==================== */

    @Override
    public Map<String, Object> question(Long userId, Long itemId) {
        ReviewItem item = getOwned(userId, itemId);

        // ① 已有模型生成的题：直接用
        ReviewQuestion q = latestGenerated(itemId);
        // ② 没有生成题（新复习项，或早期固定演示题）：按关联资料现场生成一道
        if (q == null) {
            q = tryGenerateForItem(userId, item);
        }
        // ③ 现场生成失败（没配模型/模型没返回可用题）：退回旧题兜底，尽量不阻断复习
        if (q == null) {
            q = questionMapper.selectOne(Wrappers.<ReviewQuestion>lambdaQuery()
                    .eq(ReviewQuestion::getReviewItemId, itemId)
                    .orderByDesc(ReviewQuestion::getId)
                    .last("limit 1"));
        }
        if (q == null) {
            if (item.getChunkId() == null) {
                throw new BizException(ErrorCode.NOT_FOUND,
                        "这个知识点还没有关联资料，无法出题；请到课程页把资料加入课程并生成复习题");
            }
            if (endpointProvider.optional(userId) == null) {
                throw new BizException(ErrorCode.LLM_NOT_CONFIGURED, "需要先配置一个对话模型才能自动出题");
            }
            throw new BizException(ErrorCode.UPSTREAM_TIMEOUT, "题目生成失败，可以稍后重试或换一个模型");
        }
        return toQuestionVO(q, item);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> regenerateQuestion(Long userId, Long itemId) {
        ReviewItem item = getOwned(userId, itemId);
        if (item.getChunkId() == null) {
            throw new BizException(ErrorCode.NOT_FOUND,
                    "这个知识点没有关联资料，无法换题；请到课程页基于资料生成复习题");
        }
        DocumentChunk chunk = chunkMapper.selectById(item.getChunkId());
        if (chunk == null || chunk.getContent() == null || chunk.getContent().isBlank()) {
            throw new BizException(ErrorCode.NOT_FOUND, "关联的资料片段不存在，无法换题");
        }
        ResolvedEndpoint ep = endpointProvider.optional(userId);
        if (ep == null) {
            throw new BizException(ErrorCode.LLM_NOT_CONFIGURED, "需要先配置一个对话模型才能重新出题");
        }
        Document doc = chunk.getDocumentId() == null ? null : documentMapper.selectById(chunk.getDocumentId());
        Course course = item.getCourseId() == null ? null : courseMapper.selectById(item.getCourseId());
        // 保持当前题型（单选换单选、多选换多选…）；默认单选
        ReviewQuestion prev = latestQuestion(itemId);
        String type = prev == null ? QuestionTypes.SINGLE : normalizeBankType(prev.getType());
        // 带上已有题干让模型换一个考查角度，避免「换一题」换出一模一样的题
        QuestionGenerator.GeneratedQuestion g = questionGenerator.generate(
                avoidPrompt(itemId) + buildFocus(course, doc, chunk), ep, type);
        if (g == null) {
            throw new BizException(ErrorCode.UPSTREAM_TIMEOUT, "题目生成失败，可以稍后重试或换一个模型");
        }
        ReviewQuestion q = saveGeneratedQuestion(item, g);
        log.info("复习项 #{} 换题成功（{}），新题 #{}", itemId, type, q.getId());
        return toQuestionVO(q, item);
    }

    /* ==================== 提交答案 ==================== */

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> answer(Long userId, Long itemId, String chosenKey, String answerText,
                                      Long questionId) {
        ReviewItem item = getOwned(userId, itemId);

        ReviewQuestion q;
        if (questionId != null) {
            // 按前端实际展示的那道题判分（旧题/新题并存时避免判错对象）
            q = questionMapper.selectById(questionId);
            if (q == null || !itemId.equals(q.getReviewItemId())) {
                throw new BizException(ErrorCode.NOT_FOUND, "题目不存在或不属于这个知识点");
            }
        } else {
            q = latestGenerated(itemId);
            if (q == null) {
                q = questionMapper.selectOne(Wrappers.<ReviewQuestion>lambdaQuery()
                        .eq(ReviewQuestion::getReviewItemId, itemId)
                        .orderByDesc(ReviewQuestion::getId)
                        .last("limit 1"));
            }
            if (q == null) {
                throw new BizException(ErrorCode.NOT_FOUND, "题目不存在");
            }
        }

        // 按题型判分：单选/判断比字母，多选比升序字母串，填空比参考答案；
        // 简答/论述/算法为主观题：交给 AI 对照参考答案与评分要点评分（>=60 视为答对）
        String type = normalizeQuestionType(q.getType());
        boolean correct;
        Integer score = null;
        String feedback = null;
        if (QuestionTypes.MULTI.equals(type)) {
            String chosen = QuestionTypes.normalizeKeys(chosenKey);
            String right = QuestionTypes.normalizeKeys(q.getCorrectKey());
            correct = !chosen.isEmpty() && chosen.equals(right);
        } else if (QuestionTypes.FILL.equals(type)) {
            correct = QuestionTypes.gradeFill(answerText, q.getAnswerText());
        } else if (QuestionTypes.isSubjective(type)) {
            if (answerText == null || answerText.isBlank()) {
                throw new BizException(ErrorCode.PARAM_INVALID, "请先填写作答内容再提交");
            }
            ResolvedEndpoint ep = endpointProvider.optional(userId);
            SubjectiveGrader.GradeResult gr = subjectiveGrader.grade(
                    type, q.getStem(), q.getAnswerText(), q.getExplanation(), answerText, ep);
            score = gr.score();
            feedback = gr.feedback();
            correct = score >= SubjectiveGrader.PASS_SCORE;
            log.info("主观题判分 item#{} type={} score={} fallback={}", itemId, type, score, gr.fallback());
        } else {
            correct = q.getCorrectKey() != null && chosenKey != null
                    && q.getCorrectKey().trim().equalsIgnoreCase(chosenKey.trim());
        }

        // 掌握度：答对 +12，答错 -8，夹在 0~100
        int before = item.getMastery() == null ? 0 : item.getMastery();
        int after = Math.max(0, Math.min(100, correct ? before + 12 : before - 8));

        ReviewItem patch = new ReviewItem();
        patch.setId(item.getId());
        patch.setMastery(after);
        patch.setReviewCount((item.getReviewCount() == null ? 0 : item.getReviewCount()) + 1);
        patch.setLastReviewedAt(OffsetDateTime.now());
        // 间隔重复：答对推后 3 天，答错明天再来
        patch.setDueAt(OffsetDateTime.now().plusDays(correct ? 3 : 1));
        itemMapper.updateById(patch);

        ReviewSession session = getOrCreateSession(userId);

        boolean textAnswer = QuestionTypes.FILL.equals(type) || QuestionTypes.isSubjective(type);
        ReviewAnswer ans = new ReviewAnswer();
        ans.setSessionId(session.getId());
        ans.setQuestionId(q.getId());
        ans.setChosenKey(textAnswer ? null : (chosenKey == null ? null : chosenKey.trim()));
        ans.setAnswerText(textAnswer ? answerText : null);
        ans.setScore(QuestionTypes.isSubjective(type) ? score : null);
        ans.setFeedback(QuestionTypes.isSubjective(type) ? feedback : null);
        ans.setCorrect(correct);
        ans.setSkipped(false);
        ans.setUsedHint(false);
        ans.setAnsweredAt(OffsetDateTime.now());
        answerMapper.insert(ans);

        ReviewSession sp = new ReviewSession();
        sp.setId(session.getId());
        sp.setAnswered((session.getAnswered() == null ? 0 : session.getAnswered()) + 1);
        sp.setCorrectCount((session.getCorrectCount() == null ? 0 : session.getCorrectCount())
                + (correct ? 1 : 0));
        sessionMapper.updateById(sp);

        // 回填 help_event.resolved_independently：这条曲线要的是「用完帮助后是否真的独立做对」
        markIndependently(userId, item, correct);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("correct", correct);
        out.put("type", type);
        out.put("subjective", QuestionTypes.isSubjective(type));
        out.put("score", QuestionTypes.isSubjective(type) ? score : null);
        out.put("feedback", QuestionTypes.isSubjective(type) ? feedback : null);
        out.put("correctKey", q.getCorrectKey());
        out.put("referenceAnswer", q.getAnswerText());
        out.put("explanation", q.getExplanation());
        out.put("mastery", after);
        out.put("questionId", q.getId());
        out.put("itemId", itemId);
        return out;
    }

    /* ==================== 开始一轮 ==================== */

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> start(Long userId, List<Long> itemIds) {
        List<Long> ids;
        if (itemIds == null || itemIds.isEmpty()) {
            List<ReviewItem> items = itemMapper.selectList(Wrappers.<ReviewItem>lambdaQuery()
                    .eq(ReviewItem::getUserId, userId)
                    .orderByAsc(ReviewItem::getMastery)
                    .last("limit 20"));
            ids = items.stream().map(ReviewItem::getId).toList();
        } else {
            // 只接受本人的复习项
            ids = itemMapper.selectList(Wrappers.<ReviewItem>lambdaQuery()
                            .eq(ReviewItem::getUserId, userId).in(ReviewItem::getId, itemIds))
                    .stream().map(ReviewItem::getId).toList();
        }

        ReviewSession session = new ReviewSession();
        session.setUserId(userId);
        session.setTotal(ids.size());
        session.setAnswered(0);
        session.setCorrectCount(0);
        session.setStartedAt(OffsetDateTime.now());
        sessionMapper.insert(session);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("sessionId", session.getId());
        out.put("itemIds", ids);
        return out;
    }

    /* ==================== 按课程生成复习题 ==================== */

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> generate(Long userId, Long courseId, Integer count, List<String> types) {
        Course course = getOwnedCourse(userId, courseId);
        int n = count == null || count <= 0 ? 5 : Math.min(count, MAX_GENERATE);
        // 题型：题库支持全部 7 种（单选/多选/判断/填空 + 简答/论述/算法）；不传则全部类型轮流出题
        LinkedHashSet<String> pickedTypes = new LinkedHashSet<>();
        if (types != null) {
            for (String raw : types) {
                String t = QuestionTypes.normalize(raw);
                if (t != null && QuestionTypes.BANK_TYPES.contains(t)) {
                    pickedTypes.add(t);
                }
            }
        }
        if (pickedTypes.isEmpty()) {
            pickedTypes.addAll(QuestionTypes.BANK_TYPES);
        }
        List<String> typeList = new ArrayList<>(pickedTypes);

        List<Document> docs = documentMapper.selectList(Wrappers.<Document>lambdaQuery()
                .eq(Document::getUserId, userId)
                .eq(Document::getCourseId, courseId)
                .eq(Document::getStatus, "READY")
                .orderByAsc(Document::getId));
        if (docs.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "这门课程还没有解析完成的资料：请先把资料加入课程，等解析完成后再生成复习题");
        }
        Map<Long, Document> docById = docs.stream()
                .collect(Collectors.toMap(Document::getId, d -> d, (a, b) -> a));

        // 每个资料独立取知识块：不再全课程 limit 300 后按 chunk id 排序（那会让排在后上传的资料永远轮不到）
        Map<Long, List<DocumentChunk>> chunksByDoc = new LinkedHashMap<>();
        for (Document d : docs) {
            List<DocumentChunk> list = chunkMapper.selectList(Wrappers.<DocumentChunk>lambdaQuery()
                            .select(DocumentChunk::getId, DocumentChunk::getDocumentId, DocumentChunk::getContent)
                            .eq(DocumentChunk::getDocumentId, d.getId())
                            .orderByAsc(DocumentChunk::getId))
                    .stream()
                    .filter(c -> c.getContent() != null && !c.getContent().isBlank())
                    .collect(Collectors.toCollection(ArrayList::new));
            if (list.isEmpty()) {
                log.info("课程 #{} 资料《{}》(#{}) 没有可用知识块，出题时跳过", courseId, d.getTitle(), d.getId());
            } else {
                chunksByDoc.put(d.getId(), list);
            }
        }
        if (chunksByDoc.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "课程资料里还没有可用的知识块，等解析完成或重新解析后再试");
        }

        ResolvedEndpoint ep = endpointProvider.optional(userId);
        if (ep == null) {
            throw new BizException(ErrorCode.LLM_NOT_CONFIGURED, "需要先配置一个对话模型才能自动出题");
        }

        // 出题优先级：按资料 / 知识块统计已出题次数；同一批内在各资料间公平轮流（先补出题少的资料），
        // 资料内优先本轮未用、历史出题最少的知识块——多份资料都会出题，而不是永远只出第一份
        List<ReviewItem> existing = itemMapper.selectList(Wrappers.<ReviewItem>lambdaQuery()
                .eq(ReviewItem::getUserId, userId).eq(ReviewItem::getCourseId, courseId));
        Map<Long, Long> docUse = existing.stream()
                .filter(i -> i.getDocumentId() != null)
                .collect(Collectors.groupingBy(ReviewItem::getDocumentId, Collectors.counting()));
        Map<Long, Long> chunkUse = existing.stream()
                .filter(i -> i.getChunkId() != null)
                .collect(Collectors.groupingBy(ReviewItem::getChunkId, Collectors.counting()));
        List<Long> docOrder = new ArrayList<>(chunksByDoc.keySet());
        for (List<DocumentChunk> list : chunksByDoc.values()) {
            list.sort(Comparator.comparingLong((DocumentChunk c) -> chunkUse.getOrDefault(c.getId(), 0L))
                    .thenComparing(DocumentChunk::getId));
        }

        Map<Long, Integer> docPicked = new HashMap<>();
        Map<Long, Integer> chunkPicked = new HashMap<>();
        Set<Long> usedChunksInBatch = new HashSet<>();
        int lastDocIdx = -1;

        OffsetDateTime now = OffsetDateTime.now();
        int generated = 0;
        int failed = 0;
        List<Long> itemIds = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            // 1) 选资料：优先本轮还有未用知识块的资料；在候选里选出题累计最少（历史 + 本轮），
            //    并列时从上次所选资料的下一份开始轮转，保证同一批跨资料
            boolean hasUnusedChunks = false;
            for (List<DocumentChunk> list : chunksByDoc.values()) {
                for (DocumentChunk c : list) {
                    if (!usedChunksInBatch.contains(c.getId())) {
                        hasUnusedChunks = true;
                        break;
                    }
                }
                if (hasUnusedChunks) {
                    break;
                }
            }
            int chosenIdx = -1;
            long bestWeight = Long.MAX_VALUE;
            for (int step = 0; step < docOrder.size(); step++) {
                int idx = (lastDocIdx + 1 + step) % docOrder.size();
                List<DocumentChunk> list = chunksByDoc.get(docOrder.get(idx));
                if (hasUnusedChunks && list.stream().allMatch(c -> usedChunksInBatch.contains(c.getId()))) {
                    continue;
                }
                long weight = docUse.getOrDefault(docOrder.get(idx), 0L) + docPicked.getOrDefault(docOrder.get(idx), 0);
                if (weight < bestWeight) {
                    bestWeight = weight;
                    chosenIdx = idx;
                }
            }
            if (chosenIdx < 0) {
                chosenIdx = (lastDocIdx + 1) % docOrder.size();
            }
            long chosenDocId = docOrder.get(chosenIdx);
            lastDocIdx = chosenIdx;

            // 2) 选知识块：资料内优先本轮未用、历史出题最少的块；全用过后允许复用历史最少的
            List<DocumentChunk> list = chunksByDoc.get(chosenDocId);
            DocumentChunk chunk = null;
            for (DocumentChunk c : list) {
                if (!usedChunksInBatch.contains(c.getId())) {
                    chunk = c;
                    break;
                }
            }
            if (chunk == null) {
                chunk = list.stream()
                        .min(Comparator.comparingLong((DocumentChunk c) ->
                                        chunkUse.getOrDefault(c.getId(), 0L) + chunkPicked.getOrDefault(c.getId(), 0))
                                .thenComparing(DocumentChunk::getId))
                        .orElse(null);
            }
            if (chunk == null) {
                continue;
            }
            usedChunksInBatch.add(chunk.getId());
            docPicked.merge(chosenDocId, 1, Integer::sum);
            chunkPicked.merge(chunk.getId(), 1, Integer::sum);
            Document doc = docById.get(chunk.getDocumentId());
            String type = typeList.get(i % typeList.size());
            QuestionGenerator.GeneratedQuestion g = null;
            // 单次模型输出偶发截断/格式坏时重试一次，尽量不因为一次波动少出一道题型
            for (int attempt = 0; attempt < 2 && g == null; attempt++) {
                try {
                    g = questionGenerator.generate(buildFocus(course, doc, chunk) + "\n\n题型要求：" + QuestionTypes.sectionTitle(type), ep, type);
                } catch (Exception e) {
                    log.warn("课程 #{} 生成题目异常（{}，第 {} 次）：{}", courseId, type, attempt + 1, e.getMessage());
                }
            }
            if (g == null) {
                failed++;
                continue;
            }
            ReviewItem item = new ReviewItem();
            item.setUserId(userId);
            item.setCourseId(courseId);
            item.setDocumentId(chunk.getDocumentId());
            item.setChunkId(chunk.getId());
            String subject = course.getName().length() > 64 ? course.getName().substring(0, 64) : course.getName();
            item.setSubject(subject);
            String point = g.point() == null ? "" : g.point().trim();
            if (point.isEmpty()) {
                point = "知识点 " + (i + 1);
            }
            if (point.length() > 120) {
                point = point.substring(0, 120);
            }
            item.setName(point);
            item.setMastery(0);
            item.setReviewCount(0);
            item.setDueAt(now);
            item.setCreatedAt(now);
            itemMapper.insert(item);
            saveGeneratedQuestion(item, g);
            itemIds.add(item.getId());
            generated++;
        }

        if (generated == 0) {
            String msg = failed > 0
                    ? "题目生成失败（模型没有返回可用题目），可以稍后重试或换一个模型"
                    : "题目生成失败，请稍后重试";
            throw new BizException(ErrorCode.UPSTREAM_TIMEOUT, msg);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("courseId", courseId);
        out.put("courseName", course.getName());
        out.put("generated", generated);
        out.put("failed", failed);
        out.put("types", typeList);
        out.put("sourceDocCount", chunksByDoc.size());
        out.put("itemIds", itemIds);
        log.info("课程 #{}《{}》AI 生成复习题 {} 道（失败 {}，题型 {}，来源资料 {} 份，资料分布 {}），题库新增项 {}",
                courseId, course.getName(), generated, failed, typeList, chunksByDoc.size(), docPicked, itemIds);
        return out;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void removeItem(Long userId, Long itemId) {
        ReviewItem item = getOwned(userId, itemId);
        List<ReviewQuestion> qs = questionMapper.selectList(Wrappers.<ReviewQuestion>lambdaQuery()
                .eq(ReviewQuestion::getReviewItemId, item.getId()));
        if (!qs.isEmpty()) {
            List<Long> qids = qs.stream().map(ReviewQuestion::getId).toList();
            // 作答记录引用题目，先清掉再删题目/选项
            answerMapper.delete(Wrappers.<ReviewAnswer>lambdaQuery().in(ReviewAnswer::getQuestionId, qids));
            optionMapper.delete(Wrappers.<ReviewOption>lambdaQuery().in(ReviewOption::getQuestionId, qids));
            questionMapper.delete(Wrappers.<ReviewQuestion>lambdaQuery().eq(ReviewQuestion::getReviewItemId, item.getId()));
        }
        itemMapper.deleteById(item.getId());
        log.info("复习项 #{} 已移除（课程 #{}）", itemId, item.getCourseId());
    }

    /* ==================== 内部 ==================== */

    private ReviewQuestion latestGenerated(Long itemId) {
        return questionMapper.selectOne(Wrappers.<ReviewQuestion>lambdaQuery()
                .eq(ReviewQuestion::getReviewItemId, itemId)
                .eq(ReviewQuestion::getOrigin, ORIGIN_GENERATED)
                .orderByDesc(ReviewQuestion::getId)
                .last("limit 1"));
    }

    /** 该知识点最新一道题（不分来源：生成题/旧固定题） */
    private ReviewQuestion latestQuestion(Long itemId) {
        return questionMapper.selectOne(Wrappers.<ReviewQuestion>lambdaQuery()
                .eq(ReviewQuestion::getReviewItemId, itemId)
                .orderByDesc(ReviewQuestion::getId)
                .last("limit 1"));
    }

    private static String normalizeQuestionType(String raw) {
        String t = QuestionTypes.normalize(raw);
        if (t == null || !QuestionTypes.BANK_TYPES.contains(t)) {
            return QuestionTypes.SINGLE;
        }
        return t;
    }

    /** 复习题库/换一题只用客观题（单选/多选/判断/填空） */
    private static String normalizeBankType(String raw) {
        String t = QuestionTypes.normalize(raw);
        if (t == null || !QuestionTypes.BANK_TYPES.contains(t)) {
            return QuestionTypes.SINGLE;
        }
        return t;
    }

    /**
     * 按复习项关联的知识块现场出一道题（生成并入库）。
     * 没有知识块、没有可用模型、模型输出无法解析时返回 null，由上层决定兜底/报错。
     */
    private ReviewQuestion tryGenerateForItem(Long userId, ReviewItem item) {
        if (item.getChunkId() == null) {
            return null;
        }
        DocumentChunk chunk = chunkMapper.selectById(item.getChunkId());
        if (chunk == null || chunk.getContent() == null || chunk.getContent().isBlank()) {
            return null;
        }
        ResolvedEndpoint ep = endpointProvider.optional(userId);
        if (ep == null) {
            return null;
        }
        Document doc = chunk.getDocumentId() == null ? null : documentMapper.selectById(chunk.getDocumentId());
        Course course = item.getCourseId() == null ? null : courseMapper.selectById(item.getCourseId());
        // 旧固定题是单选就仍生成单选；新知识点默认单选
        ReviewQuestion prev = latestQuestion(item.getId());
        String type = prev == null ? QuestionTypes.SINGLE : normalizeBankType(prev.getType());
        // 旧固定题还在时也告诉模型换个角度，生成的新题尽量不与旧题重复
        QuestionGenerator.GeneratedQuestion g = questionGenerator.generate(
                avoidPrompt(item.getId()) + buildFocus(course, doc, chunk), ep, type);
        if (g == null) {
            return null;
        }
        ReviewQuestion q = saveGeneratedQuestion(item, g);
        log.info("复习项 #{} 按资料生成题目 #{}（课程 {}）", item.getId(), q.getId(), item.getCourseId());
        return q;
    }

    private ReviewQuestion saveGeneratedQuestion(ReviewItem item, QuestionGenerator.GeneratedQuestion g) {
        ReviewQuestion q = new ReviewQuestion();
        q.setReviewItemId(item.getId());
        q.setType(normalizeQuestionType(g.type()));
        q.setStem(g.stem());
        q.setCorrectKey(g.correctKey());
        q.setAnswerText(g.answerText());
        q.setExplanation(g.explanation());
        q.setOrigin(ORIGIN_GENERATED);
        q.setCreatedAt(OffsetDateTime.now());
        questionMapper.insert(q);
        int seq = 1;
        for (var o : g.options() == null ? List.<QuestionGenerator.GeneratedQuestion.Option>of() : g.options()) {
            ReviewOption opt = new ReviewOption();
            opt.setQuestionId(q.getId());
            opt.setOptionKey(o.key());
            opt.setContent(o.text());
            opt.setSeq(seq++);
            optionMapper.insert(opt);
        }
        return q;
    }

    private Map<String, Object> toQuestionVO(ReviewQuestion q, ReviewItem item) {
        List<ReviewOption> options = optionMapper.selectList(
                Wrappers.<ReviewOption>lambdaQuery()
                        .eq(ReviewOption::getQuestionId, q.getId())
                        .orderByAsc(ReviewOption::getSeq));
        List<Map<String, Object>> opts = options.stream().map(o -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("key", o.getOptionKey());
            m.put("text", o.getContent());
            return m;
        }).toList();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", q.getId());
        out.put("itemId", item.getId());
        out.put("type", normalizeQuestionType(q.getType()));
        out.put("stem", q.getStem());
        // 填空题/简答题没有选项（返回空数组，前端按题型渲染输入框）
        out.put("options", opts);
        // 注意：不返回 correctKey/answerText，判题在后端做
        return out;
    }

    /** 已有题目的「换个角度」提示：把最近几道题干给模型，要求不要重复 */
    private String avoidPrompt(Long itemId) {
        List<ReviewQuestion> olds = questionMapper.selectList(Wrappers.<ReviewQuestion>lambdaQuery()
                .eq(ReviewQuestion::getReviewItemId, itemId)
                .orderByDesc(ReviewQuestion::getId)
                .last("limit 3"));
        if (olds.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder("请换一个新的考查角度，不要与以下已有题目重复：\n");
        for (ReviewQuestion o : olds) {
            if (o.getStem() != null && !o.getStem().isBlank()) {
                sb.append("- ").append(truncate(o.getStem(), 90)).append('\n');
            }
        }
        sb.append('\n');
        return sb.toString();
    }

    private String buildFocus(Course course, Document doc, DocumentChunk chunk) {
        StringBuilder sb = new StringBuilder();
        if (course != null) {
            sb.append("课程：").append(course.getName()).append('\n');
        }
        if (doc != null) {
            sb.append("资料《").append(doc.getTitle()).append("》：\n");
        }
        sb.append(chunk.getContent() == null ? "" : truncate(chunk.getContent(), 1400));
        return sb.toString();
    }

    private String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max);
    }

    /** 取进行中的会话，没有就新建一个 */
    private ReviewSession getOrCreateSession(Long userId) {
        ReviewSession s = sessionMapper.selectOne(Wrappers.<ReviewSession>lambdaQuery()
                .eq(ReviewSession::getUserId, userId)
                .isNull(ReviewSession::getFinishedAt)
                .orderByDesc(ReviewSession::getId)
                .last("limit 1"));
        if (s != null) {
            return s;
        }
        ReviewSession created = new ReviewSession();
        created.setUserId(userId);
        created.setTotal(0);
        created.setAnswered(0);
        created.setCorrectCount(0);
        created.setStartedAt(OffsetDateTime.now());
        sessionMapper.insert(created);
        return created;
    }

    /**
     * 回填「这次帮助之后，学生是否真的独立做对了」。
     * 找不到就跳过——不能因为缺一条关联就让答题失败。
     */
    private void markIndependently(Long userId, ReviewItem item, boolean correct) {
        Long eventId = helpEventMapper.findEventForReview(userId, item.getChunkId());
        if (eventId == null) {
            log.debug("复习项 #{} 没有关联到干预事件，跳过回填", item.getId());
            return;
        }
        HelpEvent patch = new HelpEvent();
        patch.setId(eventId);
        patch.setResolvedIndependently(correct);
        helpEventMapper.updateById(patch);
        log.debug("干预事件 #{} 标记独立复现={}", eventId, correct);
    }

    private ReviewItem getOwned(Long userId, Long itemId) {
        ReviewItem item = itemMapper.selectById(itemId);
        if (item == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "复习项不存在");
        }
        if (!userId.equals(item.getUserId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权访问该复习项");
        }
        return item;
    }

    private Course getOwnedCourse(Long userId, Long courseId) {
        Course course = courseId == null ? null : courseMapper.selectById(courseId);
        if (course == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "课程不存在");
        }
        if (!userId.equals(course.getUserId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权操作这门课程");
        }
        return course;
    }

    private static String iso(OffsetDateTime t) {
        return t == null ? null : t.toString();
    }
}
