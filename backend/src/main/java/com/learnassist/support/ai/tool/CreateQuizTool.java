package com.learnassist.support.ai.tool;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.JsonNode;
import com.learnassist.mapper.ConversationMapper;
import com.learnassist.mapper.DocumentChunkMapper;
import com.learnassist.mapper.DocumentMapper;
import com.learnassist.mapper.ReviewItemMapper;
import com.learnassist.mapper.ReviewOptionMapper;
import com.learnassist.mapper.ReviewQuestionMapper;
import com.learnassist.model.entity.AiArtifact;
import com.learnassist.model.entity.Conversation;
import com.learnassist.model.entity.Document;
import com.learnassist.model.entity.DocumentChunk;
import com.learnassist.model.entity.ReviewItem;
import com.learnassist.model.entity.ReviewOption;
import com.learnassist.model.entity.ReviewQuestion;
import com.learnassist.service.ArtifactService;
import com.learnassist.support.ai.PipelineContext;
import com.learnassist.support.ai.generate.QuestionGenerator;
import com.learnassist.support.ai.retrieve.RetrievalHit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 出题（有副作用的工具）：围绕主题/文档出单选题（1~4 道），
 * 每道题建一个复习项 + 题目/选项（进入「复习」队列），同时生成一份练习卷文件（不含答案）。
 *
 * <p>取源优先级：指定 documentId 的知识块 → 本轮检索命中的知识块 → 按主题关键词匹配学生的知识块
 * → 会话挂载文档的知识块。找不到资料就明确说无法出题，不编题。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CreateQuizTool implements AgentTool {

    private final ReviewItemMapper reviewItemMapper;
    private final ReviewQuestionMapper reviewQuestionMapper;
    private final ReviewOptionMapper reviewOptionMapper;
    private final DocumentChunkMapper chunkMapper;
    private final DocumentMapper documentMapper;
    private final com.learnassist.mapper.CourseMapper courseMapper;
    private final ConversationMapper conversationMapper;
    private final ArtifactService artifactService;
    private final QuestionGenerator questionGenerator;

    @Override
    public String label() {
        return "出题并加入复习";
    }

    @Override
    public ToolSpec spec() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("topic", Map.of("type", "string", "description", "出题主题/知识点，例如「进程调度」「TCP 拥塞控制」"));
        props.put("count", Map.of("type", "integer", "description", "题目数量，1~4，默认 2"));
        props.put("documentId", Map.of("type", "integer", "description", "可选：从指定文档出题（先用 list_documents 查看 id）"));
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", props);
        schema.put("required", List.of("topic"));
        return new ToolSpec("create_quiz",
                "围绕一个主题或某份文档出单选题（1~4 道），题目会加入学生的复习队列并生成一份练习卷文件。学生说「出几道题/考考我/来套练习」时调用。",
                schema);
    }

    @Override
    public String execute(PipelineContext ctx, String arguments) {
        JsonNode args = ToolArgs.parse(arguments);
        String topic = ToolArgs.oneLine(ToolArgs.text(args, "topic"));
        if (topic.isEmpty()) {
            topic = "本次对话内容";
        }
        topic = ToolArgs.cut(topic, 40);
        int count = args.path("count").asInt(2);
        count = Math.max(1, Math.min(4, count));
        Long docId = ToolArgs.longVal(args, "documentId");

        List<DocumentChunk> chunks = pickChunks(ctx, topic, docId);
        if (chunks.isEmpty()) {
            ctx.addToolAction(ToolAction.fail("create_quiz", label(), "没有找到与「" + topic + "」相关的资料片段，未出题"));
            return "没有找到与「" + topic + "」相关的资料片段，无法出题。可以先用 search_more 换个关键词查一下，或先让学生上传相关资料。";
        }

        List<QuestionGenerator.GeneratedQuestion> generated = new ArrayList<>();
        List<DocumentChunk> origins = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            DocumentChunk c = chunks.get(i % chunks.size());
            String focus = "主题：" + topic + "\n资料片段：\n"
                    + (c.getContent() == null ? "" : c.getContent());
            var g = questionGenerator.generate(focus, ctx.getEndpoint());
            if (g != null) {
                generated.add(g);
                origins.add(c);
            }
        }
        if (generated.isEmpty()) {
            ctx.addToolAction(ToolAction.fail("create_quiz", label(), "题目生成失败，未新增复习题"));
            return "题目生成失败（模型输出无法解析或调用失败），这次没有新增复习题。可以稍后再试。";
        }

        OffsetDateTime now = OffsetDateTime.now();
        List<Long> itemIds = new ArrayList<>();
        StringBuilder md = new StringBuilder("# 「").append(topic).append("」练习（")
                .append(generated.size()).append(" 题）\n\n")
                .append("> 由学伴智能体自动出题；答案与解析在「复习」页作答后可见。\n\n");
        int idx = 1;
        for (int i = 0; i < generated.size(); i++) {
            var g = generated.get(i);
            DocumentChunk c = origins.get(i);

            // 资料已归入某门课程时，出的题自动进那门课的题库
            Document srcDoc = c.getDocumentId() == null ? null : documentMapper.selectById(c.getDocumentId());
            String point = g.point() == null ? "" : g.point().trim();
            if (point.isEmpty()) {
                point = topic;
            }
            ReviewItem item = new ReviewItem();
            item.setUserId(ctx.getUserId());
            item.setCourseId(srcDoc == null ? null : srcDoc.getCourseId());
            item.setDocumentId(c.getDocumentId());
            item.setChunkId(c.getId());
            item.setSubject(srcDoc == null || srcDoc.getCourseId() == null ? null : courseNameCache(srcDoc.getCourseId()));
            item.setName(point + (generated.size() > 1 ? " · " + idx : ""));
            item.setMastery(0);
            item.setReviewCount(0);
            item.setDueAt(now);
            item.setCreatedAt(now);
            reviewItemMapper.insert(item);
            itemIds.add(item.getId());

            ReviewQuestion q = new ReviewQuestion();
            q.setReviewItemId(item.getId());
            q.setType("SINGLE");
            q.setStem(g.stem());
            q.setCorrectKey(g.correctKey());
            q.setExplanation(g.explanation());
            q.setOrigin("GENERATED");
            q.setCreatedAt(now);
            reviewQuestionMapper.insert(q);

            int seq = 1;
            for (var o : g.options()) {
                ReviewOption ro = new ReviewOption();
                ro.setQuestionId(q.getId());
                ro.setOptionKey(o.key());
                ro.setContent(o.text());
                ro.setSeq(seq++);
                reviewOptionMapper.insert(ro);
            }

            md.append(idx).append(". ").append(g.stem()).append('\n');
            for (var o : g.options()) {
                md.append("   - ").append(o.key()).append(". ").append(o.text()).append('\n');
            }
            md.append('\n');
            idx++;
        }

        AiArtifact a = artifactService.save(ctx.getUserId(), ctx.getConversationId(), "quiz",
                "「" + topic + "」练习", "md", md.toString());
        ctx.addToolAction(new ToolAction("create_quiz", label(),
                "已出 " + generated.size() + " 道题并加入复习", List.of(a.getId())));
        log.info("AI 为学生 #{} 出题 {} 道（主题 {}），复习项 {}", ctx.getUserId(),
                generated.size(), topic, itemIds);

        StringBuilder sb = new StringBuilder();
        sb.append("已为「").append(topic).append("」生成 ").append(generated.size())
                .append(" 道单选题并加入复习队列（复习项 id：").append(itemIds)
                .append("），同时保存了练习卷文件《").append(a.getTitle()).append("》。题目：\n");
        for (int i = 0; i < generated.size(); i++) {
            sb.append(i + 1).append(". ").append(generated.get(i).stem()).append('\n');
        }
        sb.append("请在回答里告诉学生已加入复习并提示去「复习」页作答；不要在回答里透露正确答案。");
        return sb.toString();
    }

    /** 课程名用作复习项学科标签（subject 列最长 64） */
    private String courseNameCache(Long courseId) {
        if (courseId == null) {
            return null;
        }
        com.learnassist.model.entity.Course c = courseMapper.selectById(courseId);
        if (c == null || c.getName() == null) {
            return null;
        }
        return c.getName().length() > 64 ? c.getName().substring(0, 64) : c.getName();
    }

    private List<DocumentChunk> pickChunks(PipelineContext ctx, String topic, Long docId) {
        if (docId != null) {
            Document d = documentMapper.selectById(docId);
            if (d != null && ctx.getUserId().equals(d.getUserId())) {
                return chunkMapper.selectList(Wrappers.<DocumentChunk>lambdaQuery()
                        .eq(DocumentChunk::getDocumentId, docId)
                        .orderByAsc(DocumentChunk::getId)
                        .last("limit 8"));
            }
        }

        if (ctx.getHits() != null && !ctx.getHits().isEmpty()) {
            List<Long> ids = ctx.getHits().stream().map(RetrievalHit::getChunkId)
                    .filter(Objects::nonNull).distinct().limit(4).toList();
            if (!ids.isEmpty()) {
                List<DocumentChunk> list = chunkMapper.selectBatchIds(ids);
                if (!list.isEmpty()) {
                    return list;
                }
            }
        }

        List<Long> docIds = documentMapper.selectList(Wrappers.<Document>lambdaQuery()
                        .eq(Document::getUserId, ctx.getUserId()))
                .stream().map(Document::getId).toList();
        if (!docIds.isEmpty()) {
            String kw = topic.replaceAll("\\s+", "");
            if (kw.length() > 20) {
                kw = kw.substring(0, 20);
            }
            List<DocumentChunk> list = chunkMapper.selectList(Wrappers.<DocumentChunk>lambdaQuery()
                    .in(DocumentChunk::getDocumentId, docIds)
                    .like(DocumentChunk::getContent, kw)
                    .orderByAsc(DocumentChunk::getId)
                    .last("limit 4"));
            if (!list.isEmpty()) {
                return list;
            }
        }

        if (ctx.getConversationId() != null) {
            Conversation conv = conversationMapper.selectById(ctx.getConversationId());
            if (conv != null && conv.getSourceDocumentId() != null) {
                return chunkMapper.selectList(Wrappers.<DocumentChunk>lambdaQuery()
                        .eq(DocumentChunk::getDocumentId, conv.getSourceDocumentId())
                        .orderByAsc(DocumentChunk::getId)
                        .last("limit 4"));
            }
        }
        return List.of();
    }
}
