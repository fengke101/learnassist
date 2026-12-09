package com.learnassist.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.learnassist.common.exception.BizException;
import com.learnassist.common.exception.ErrorCode;
import com.learnassist.mapper.HelpEventMapper;
import com.learnassist.mapper.ReviewAnswerMapper;
import com.learnassist.mapper.ReviewItemMapper;
import com.learnassist.mapper.ReviewOptionMapper;
import com.learnassist.mapper.ReviewQuestionMapper;
import com.learnassist.mapper.ReviewSessionMapper;
import com.learnassist.model.entity.HelpEvent;
import com.learnassist.model.entity.ReviewAnswer;
import com.learnassist.model.entity.ReviewItem;
import com.learnassist.model.entity.ReviewOption;
import com.learnassist.model.entity.ReviewQuestion;
import com.learnassist.model.entity.ReviewSession;
import com.learnassist.service.ReviewService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class ReviewServiceImpl implements ReviewService {

    private final ReviewItemMapper itemMapper;
    private final ReviewQuestionMapper questionMapper;
    private final ReviewOptionMapper optionMapper;
    private final ReviewSessionMapper sessionMapper;
    private final ReviewAnswerMapper answerMapper;
    private final HelpEventMapper helpEventMapper;
    private final com.learnassist.mapper.DocumentChunkMapper chunkMapper;
    private final com.learnassist.support.llm.ChatEndpointProvider endpointProvider;
    private final com.learnassist.support.ai.generate.QuestionGenerator questionGenerator;

    @Override
    public Map<String, Object> question(Long userId, Long itemId) {
        ReviewItem item = getOwned(userId, itemId);

        ReviewQuestion q = questionMapper.selectOne(Wrappers.<ReviewQuestion>lambdaQuery()
                .eq(ReviewQuestion::getReviewItemId, itemId)
                .orderByAsc(ReviewQuestion::getId)
                .last("limit 1"));

        if (q == null) {
            // 没有现成题目时现场生成一道，生成成功就存下来复用
            q = generateAndSave(userId, item);
        }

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
        out.put("stem", q.getStem());
        out.put("options", opts);
        // 注意：不返回 correctKey，判题在后端做
        return out;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> answer(Long userId, Long itemId, String chosenKey) {
        ReviewItem item = getOwned(userId, itemId);

        ReviewQuestion q = questionMapper.selectOne(Wrappers.<ReviewQuestion>lambdaQuery()
                .eq(ReviewQuestion::getReviewItemId, itemId)
                .orderByAsc(ReviewQuestion::getId)
                .last("limit 1"));
        if (q == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "题目不存在");
        }

        boolean correct = q.getCorrectKey() != null && q.getCorrectKey().equalsIgnoreCase(chosenKey);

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

        // 记录作答。review_answer.session_id 是 NOT NULL，
        // 没有进行中的会话就先开一个
        ReviewSession session = getOrCreateSession(userId);

        ReviewAnswer ans = new ReviewAnswer();
        ans.setSessionId(session.getId());
        ans.setQuestionId(q.getId());
        ans.setChosenKey(chosenKey);
        ans.setCorrect(correct);
        ans.setSkipped(false);
        ans.setUsedHint(false);
        ans.setAnsweredAt(OffsetDateTime.now());
        answerMapper.insert(ans);

        // 会话计数
        ReviewSession sp = new ReviewSession();
        sp.setId(session.getId());
        sp.setAnswered((session.getAnswered() == null ? 0 : session.getAnswered()) + 1);
        sp.setCorrectCount((session.getCorrectCount() == null ? 0 : session.getCorrectCount())
                + (correct ? 1 : 0));
        sessionMapper.updateById(sp);

        // 回填 help_event.resolved_independently：
        // 这条曲线要的就是「用完帮助后是否真的独立做对」
        markIndependently(userId, item, correct);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("correct", correct);
        out.put("correctKey", q.getCorrectKey());
        out.put("explanation", q.getExplanation());
        out.put("mastery", after);
        return out;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> start(Long userId, List<Long> itemIds) {
        List<ReviewItem> items = itemMapper.selectList(Wrappers.<ReviewItem>lambdaQuery()
                .eq(ReviewItem::getUserId, userId)
                .orderByAsc(ReviewItem::getMastery)
                .last("limit 20"));

        List<Long> ids = (itemIds == null || itemIds.isEmpty())
                ? items.stream().map(ReviewItem::getId).toList()
                : itemIds;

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

    /* ==================== 内部 ==================== */

    /**
     * 用 LLM 从知识块生成一道题并入库。
     *
     * <p>三道防线：
     * 1. 复习项没关联知识块 → 明确告诉用户，不硬编
     * 2. 没有可用模型端点 → 同上
     * 3. 模型输出解析失败 → 同样给可读提示，而不是 500
     */
    private ReviewQuestion generateAndSave(Long userId, ReviewItem item) {
        if (item.getChunkId() == null) {
            throw new BizException(ErrorCode.NOT_FOUND,
                    "这个知识点还没有关联资料，无法出题。请在文档库中重新生成复习项");
        }
        var chunk = chunkMapper.selectById(item.getChunkId());
        if (chunk == null || chunk.getContent() == null || chunk.getContent().isBlank()) {
            throw new BizException(ErrorCode.NOT_FOUND, "关联的知识块内容为空，无法出题");
        }

        var ep = endpointProvider.optional(userId);
        if (ep == null) {
            throw new BizException(ErrorCode.LLM_NOT_CONFIGURED,
                    "需要先配置一个对话模型才能自动出题");
        }

        log.info("为复习项 #{} 生成题目（模型 {}）", item.getId(), ep.modelKey());
        var generated = questionGenerator.generate(chunk.getContent(), ep);
        if (generated == null) {
            throw new BizException(ErrorCode.UPSTREAM_TIMEOUT,
                    "题目生成失败，可以稍后重试或换一个模型");
        }

        ReviewQuestion q = new ReviewQuestion();
        q.setReviewItemId(item.getId());
        q.setStem(generated.stem());
        q.setCorrectKey(generated.correctKey());
        q.setExplanation(generated.explanation());
        q.setCreatedAt(OffsetDateTime.now());
        questionMapper.insert(q);

        int seq = 1;
        for (var o : generated.options()) {
            ReviewOption opt = new ReviewOption();
            opt.setQuestionId(q.getId());
            opt.setOptionKey(o.key());
            opt.setContent(o.text());
            opt.setSeq(seq++);
            optionMapper.insert(opt);
        }

        log.info("题目已生成 #{} 选项 {} 个", q.getId(), generated.options().size());
        return q;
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
     *
     * <p>这是理解度曲线的第二个数据点。路径是
     * review_item.chunk_id → message_citation → message → help_event，
     * 也就是找到「这个知识点当初是被哪次回答帮助过的」。
     *
     * <p>找不到就跳过——不能因为缺一条关联就让答题失败。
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
}