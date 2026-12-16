package com.learnassist.support.ai.preflight;

import com.fasterxml.jackson.databind.JsonNode;
import com.learnassist.support.ai.PipelineContext;
import com.learnassist.support.ai.generate.ChatGenerator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 提示词优化（预生成阶段第一段）。
 *
 * <p>学生点发送后，先把原话整理成一条清晰、具体、可直接回答的提问，再进入检索与生成。
 * 优化只做两件事：补全指代、把模糊的诉求说具体；不得替学生改主意、不得回答问题。
 *
 * <p>任何失败（模型调用失败、输出不是 JSON、字段为空）都退回原话继续跑管线——
 * 预生成只能是增强，不能成为新的失败点。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PromptOptimizer {

    private final ChatGenerator generator;

    private static final String SYSTEM = """
            你是学习助手的「提问整理器」。学生的原话会被你改写成一条清晰、具体、可直接回答的提问；你不要回答这个问题。
            规则：
            1. 必须保留学生的真实意图和范围。学生若明确要求「只给提示」「不要给答案」「直接告诉我答案」，必须原样保留这条限制。
            2. 结合最近几轮对话补全指代（这个、那章、上面说的），但不得编造学生没有提供的信息。
            3. 把笼统的问题具体化：写清对象与想要的产出（解释/对比/推导/举例/总结/出题/列计划/生成文件）。不要添加学生没要求的大任务。
            4. 学生的话里如果包含让 AI 操作的要求（总结文档、出题、建立任务清单、生成文件），保留操作意图与对象。
            5. 用中文；不超过 120 字；保持学生提问的语气。
            只输出 JSON，不要解释、不要 markdown 代码块：{"optimized":"优化后的提问"}
            """;

    /** 把学生的原话整理成更清晰的提问；失败返回原话 */
    public String optimize(PipelineContext ctx) {
        String raw = ctx.getRawQuestion();
        if (raw == null || raw.isBlank()) {
            return raw;
        }
        try {
            StringBuilder out = new StringBuilder();
            generator.stream(
                    new ChatGenerator.GenerateRequest(ctx.getEndpoint(), SYSTEM, buildUser(raw, ctx), 0.2, 300),
                    out::append, u -> { });
            JsonNode root = AiJson.parse(out.toString());
            String optimized = root == null ? "" : root.path("optimized").asText("").trim();
            if (optimized.isEmpty()) {
                log.debug("提示词优化没有返回有效结果，使用原话");
                return raw;
            }
            optimized = AiJson.cut(optimized, 400);
            log.info("提问优化：{} → {}", brief(raw), brief(optimized));
            return optimized;
        } catch (Exception e) {
            log.warn("提示词优化失败，使用原提问继续：{}", e.getMessage());
            return raw;
        }
    }

    private String buildUser(String raw, PipelineContext ctx) {
        StringBuilder sb = new StringBuilder();
        sb.append("学生原话：").append(raw).append('\n');
        String hist = recentHistory(ctx);
        if (!hist.isEmpty()) {
            sb.append("\n最近对话（供补全指代用，可能不完整）：\n").append(hist);
        }
        sb.append("\n请输出 JSON：{\"optimized\":\"...\"}");
        return sb.toString();
    }

    private String recentHistory(PipelineContext ctx) {
        List<PipelineContext.HistoryTurn> all = ctx.getHistory();
        if (all == null || all.isEmpty()) {
            return "";
        }
        List<PipelineContext.HistoryTurn> tail = new ArrayList<>(all);
        if (tail.size() > 4) {
            tail = tail.subList(tail.size() - 4, tail.size());
        }
        StringBuilder sb = new StringBuilder();
        for (PipelineContext.HistoryTurn t : tail) {
            String who = "USER".equalsIgnoreCase(t.getRole()) ? "学生" : "助手";
            sb.append(who).append("：").append(AiJson.cut(oneLine(t.getContent()), 120)).append('\n');
        }
        return sb.toString();
    }

    static String oneLine(String s) {
        return s == null ? "" : s.replaceAll("\\s+", " ").trim();
    }

    static String brief(String s) {
        String t = oneLine(s);
        return t.length() <= 28 ? t : t.substring(0, 28) + "…";
    }
}
