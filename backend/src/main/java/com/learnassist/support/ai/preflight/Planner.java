package com.learnassist.support.ai.preflight;

import com.fasterxml.jackson.databind.JsonNode;
import com.learnassist.support.ai.PipelineContext;
import com.learnassist.support.ai.generate.ChatGenerator;
import com.learnassist.support.ai.retrieve.RetrievalHit;
import com.learnassist.support.ai.tool.ToolRegistry;
import com.learnassist.support.ai.tool.ToolSpec;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 生成前的回答计划（预生成阶段第二段）。
 *
 * <p>拿到优化后的提问、意图、检索到的资料标题和可用工具清单，让模型先排一个 1~4 步的计划；
 * 主回答模型随后按计划执行（需要操作能力时调用对应工具）。
 *
 * <p>计划只影响给模型看的系统提示与前端展示，不改变既有判定（帮助强度仍由规则链决定）。
 * 失败、解析不出、步骤为空 → 用一句「直接回答问题」的默认计划兜底。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class Planner {

    private final ChatGenerator generator;
    private final ToolRegistry toolRegistry;

    private static final int MAX_STEPS = 5;

    private static final String SYSTEM = """
            你是学习助手的「回答计划员」。根据学生提问、意图、检索到的资料与可用工具，先写一份简短的执行计划，交给后面的回答模型执行；你不要回答学生。
            规则：
            1. 计划 1~4 步，每一步一句话，按执行顺序排列。问题简单时只写 1 步。
            2. 如果学生的请求可以用工具完成（查看资料、总结文档、出题、生成文件、建立任务清单、查薄弱点等），在对应步骤的 tools 里填下面列出的工具名；只能填列出的工具名。不需要工具时 tools 为空数组。
            3. 不要排无关工具，不要编造资料。
            4. 用中文。
            只输出 JSON，不要解释、不要 markdown 代码块：
            {"goal":"一句话目标","steps":[{"title":"步骤名","detail":"这一步做什么","tools":["tool_name"]}]}
            """;

    /** 生成计划；任何异常都走默认计划 */
    public Plan plan(PipelineContext ctx) {
        try {
            StringBuilder out = new StringBuilder();
            generator.stream(
                    new ChatGenerator.GenerateRequest(ctx.getEndpoint(), SYSTEM, buildUser(ctx), 0.2, 500),
                    out::append, u -> { });
            Plan p = parse(out.toString());
            if (p != null) {
                log.info("回答计划：goal={} 共 {} 步", p.goal(), p.steps().size());
                return p;
            }
            log.debug("计划 JSON 无法解析，使用默认计划");
        } catch (Exception e) {
            log.warn("计划生成失败，使用默认计划：{}", e.getMessage());
        }
        return fallback(ctx.getQuestion());
    }

    public Plan fallback(String question) {
        String goal = question == null || question.isBlank()
                ? "回答学生的问题" : AiJson.cut(PromptOptimizer.oneLine(question), 80);
        return new Plan(goal, List.of(new Plan.Step(
                "直接回答问题", "基于已有资料与知识，直接、清楚地回答学生的问题", List.of())));
    }

    /** 解析并做白名单校验（工具名只能来自已注册工具）；不合法返回 null */
    public Plan parse(String raw) {
        JsonNode root = AiJson.parse(raw);
        if (root == null) {
            return null;
        }
        String goal = root.path("goal").asText("").trim();
        List<Plan.Step> steps = new ArrayList<>();
        JsonNode arr = root.path("steps");
        if (arr.isArray()) {
            for (JsonNode n : arr) {
                String title = AiJson.cut(n.path("title").asText("").trim(), 60);
                if (title.isEmpty()) {
                    continue;
                }
                String detail = AiJson.cut(n.path("detail").asText("").trim().replaceAll("\\s+", " "), 200);
                List<String> tools = new ArrayList<>();
                JsonNode ts = n.path("tools");
                if (ts.isArray()) {
                    for (JsonNode t : ts) {
                        String name = t.asText("").trim();
                        if (toolRegistry.has(name) && !tools.contains(name) && tools.size() < 3) {
                            tools.add(name);
                        }
                    }
                }
                steps.add(new Plan.Step(title, detail, tools));
                if (steps.size() >= MAX_STEPS) {
                    break;
                }
            }
        }
        if (steps.isEmpty()) {
            return null;
        }
        return new Plan(AiJson.cut(goal.isEmpty() ? steps.get(0).title() : goal, 120), steps);
    }

    private String buildUser(PipelineContext ctx) {
        StringBuilder sb = new StringBuilder();
        sb.append("学生提问（已优化）：").append(PromptOptimizer.oneLine(ctx.getQuestion())).append('\n');
        sb.append("意图：").append(ctx.getIntent() == null ? "未判定" : ctx.getIntent().name()).append('\n');

        List<RetrievalHit> hits = ctx.getHits();
        if (hits != null && !hits.isEmpty()) {
            sb.append("\n检索到的资料（最多 5 条）：\n");
            int i = 1;
            for (RetrievalHit h : hits) {
                if (i > 5) {
                    break;
                }
                sb.append('[').append(i++).append("] 《").append(h.getDocTitle()).append('》');
                String anchor = h.anchor();
                if (anchor != null && !anchor.isEmpty()) {
                    sb.append(' ').append(anchor);
                }
                sb.append("：").append(AiJson.cut(PromptOptimizer.oneLine(h.getContent()), 80)).append('\n');
            }
        } else {
            sb.append("\n（没有检索到资料）\n");
        }

        sb.append("\n可用工具：\n");
        for (ToolSpec spec : toolRegistry.specs()) {
            sb.append("- ").append(spec.name()).append("：")
                    .append(AiJson.cut(PromptOptimizer.oneLine(spec.description()), 70)).append('\n');
        }
        sb.append("\n请输出 JSON 计划。");
        return sb.toString();
    }
}
