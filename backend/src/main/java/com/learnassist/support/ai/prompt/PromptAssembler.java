package com.learnassist.support.ai.prompt;

import com.learnassist.support.ai.PipelineContext;
import com.learnassist.support.ai.preflight.Plan;
import com.learnassist.support.ai.retrieve.RetrievalHit;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 提示词组装。按顺序拼接：
 *
 * <pre>
 *   ① 保护段      GuardrailPrompt，硬编码，任何预设都改不了
 *   ② 预设提示词  用户在预设里写的角色与风格
 *   ③ 帮助强度指令 运行时按干预判定拼接，L1/L2/L3 三套措辞
 *   ④ 回答计划    预生成阶段排好的步骤（跳过预生成时没有这一段）
 *   ⑤ 操作能力    告诉模型可调用哪些工具、调用后怎么向学生交代
 *   ⑥ 检索资料    运行时的证据，带 [编号] 供模型引用
 * </pre>
 *
 * <p>顺序不能变：保护段必须在最前，模型的注意力会优先服从靠前的强约束；
 * 资料必须在最后，紧挨着用户提问，召回才准。
 */
@Component
public class PromptAssembler {

    /** 帮助强度的三种措辞。这是运行时行为，不属于预设。 */
    private static final String L1 = """
            【本次帮助强度：直接解答】
            这次给出完整解答：说清概念、给出关键步骤、必要时举例。
            """;

    private static final String L2 = """
            【本次帮助强度：给提示】
            这次【不要】给出完整答案。只提供：
            - 解题的切入方向（一到两句）
            - 一到两个供学生自查的检查点
            结尾问一句「你先试试这一步，卡住再告诉我」。总共不超过 150 字。
            """;

    private static final String L3 = """
            【本次帮助强度：引导思考】
            这次【完全不】给答案，也【不】给步骤。只用一到两个反问引导学生自己想。
            语气要平和，不能像质问。总共不超过 80 字。
            """;

    private static final String TOOL_GUIDE = """
            【可用的操作能力】
            除了回答问题，你还可以调用工具完成操作（以本次请求给出的工具清单为准）：
            - 翻查资料、查复习记录、回看历史提问、查看学生资料清单、查看薄弱点、查看待办；
            - 提炼某份文档为总结文件（summarize_document）；
            - 生成并保存学习文件（save_file：笔记、提纲、对比表、思维导图等 Markdown/TXT）；
            - 出单选题并加入复习队列（create_quiz）；
            - 建立学习任务清单（create_todos）。
            当学生的请求需要这些操作时，先调用对应工具再回答，不要只说「你可以自己去做」。
            工具调用结果学生能看到；最终回答里用一两句话说明做了什么（文件名、题目数量、待办条数）。
            """;

    public AssembledPrompt assemble(PipelineContext ctx) {
        StringBuilder sys = new StringBuilder();

        // ① 保护段
        sys.append(GuardrailPrompt.TEXT).append("\n");

        // ② 预设提示词
        String presetPrompt = ctx.getPresetPrompt();
        if (presetPrompt != null && !presetPrompt.isBlank()) {
            sys.append("\n【角色设定】\n").append(presetPrompt.trim()).append("\n");
        }

        // ③ 帮助强度
        String level = ctx.getDecision() == null ? "L2" : ctx.getDecision().getLevel();
        sys.append("\n").append(switch (level) {
            case "L1" -> L1;
            case "L3" -> L3;
            default -> L2;
        });

        // ④ 回答计划（预生成阶段产出；没有就不拼）
        Plan plan = ctx.getPlan();
        if (plan != null && plan.steps() != null && !plan.steps().isEmpty()) {
            sys.append("\n【回答计划】（生成前拟定，请按此执行）\n");
            if (plan.goal() != null && !plan.goal().isBlank()) {
                sys.append("目标：").append(plan.goal()).append('\n');
            }
            int i = 1;
            for (Plan.Step step : plan.steps()) {
                sys.append(i++).append(". ").append(step.title());
                if (step.detail() != null && !step.detail().isBlank()) {
                    sys.append("：").append(step.detail());
                }
                if (step.tools() != null && !step.tools().isEmpty()) {
                    sys.append("（计划使用的工具：").append(String.join("、", step.tools())).append("）");
                }
                sys.append('\n');
            }
            sys.append("如计划与实际不符，可按实际情况调整。\n");
        }

        // ⑤ 操作能力说明
        sys.append("\n").append(TOOL_GUIDE);

        // ⑥ 检索资料
        List<RetrievalHit> hits = ctx.getHits();
        if (hits != null && !hits.isEmpty()) {
            sys.append("\n【参考资料】（来自学生自己的课件，引用时用 [编号]）\n");
            for (int i = 0; i < hits.size(); i++) {
                RetrievalHit h = hits.get(i);
                sys.append("[%d] 《%s》%s\n%s\n\n"
                        .formatted(i + 1, h.getDocTitle(),
                                h.anchor().isEmpty() ? "" : " " + h.anchor(),
                                truncate(h.getContent(), 600)));
            }
        } else {
            sys.append("\n【参考资料】本次没有检索到学生自己的资料。\n");
        }

        return new AssembledPrompt(sys.toString(), ctx.getQuestion());
    }

    private String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }
}
