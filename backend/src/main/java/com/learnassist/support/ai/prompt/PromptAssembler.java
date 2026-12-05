package com.learnassist.support.ai.prompt;

import com.learnassist.support.ai.PipelineContext;
import com.learnassist.support.ai.retrieve.RetrievalHit;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 提示词组装。
 *
 * <p>干预级别直接决定系统提示的措辞——这是"节制"真正落地的地方。
 * 同样的问题，L1 让它讲全，L2 只给方向，L3 只反问。
 */
@Component
public class PromptAssembler {

    private static final String BASE = """
            你是 LearnAssist 的学习助手，服务对象是中国大学生。
            要求：
            1. 用中文回答，语言简洁，不堆砌术语。
            2. 讲清楚"为什么"，不要只给结论。
            3. 不确定的内容要明说，不要编造。
            """;

    /** 三种帮助强度的指令差异 */
    private static final String L1 = """
            这次直接给出完整解答：说清概念、给出关键步骤。
            """;

    private static final String L2 = """
            这次【不要】给出完整答案。只提供：
            - 解题的切入方向（一到两句）
            - 一到两个供学生自查的检查点
            结尾问一句"你先试试这一步，卡住再告诉我"。总共不超过 150 字。
            """;

    private static final String L3 = """
            这次【完全不】给答案，也【不】给步骤。只用一到两个反问引导学生自己想：
            比如"你觉得这里的关键约束是什么？"
            总共不超过 80 字。语气要平和，不能像质问。
            """;

    public AssembledPrompt assemble(PipelineContext ctx) {
        StringBuilder sys = new StringBuilder(BASE);

        String level = ctx.getDecision() == null ? "L2" : ctx.getDecision().getLevel();
        sys.append("\n").append(switch (level) {
            case "L1" -> L1;
            case "L3" -> L3;
            default -> L2;
        });

        List<RetrievalHit> hits = ctx.getHits();
        if (hits != null && !hits.isEmpty()) {
            sys.append("\n参考资料（来自学生自己的课件，用 [编号] 标注你引用到的条目）：\n");
            for (int i = 0; i < hits.size(); i++) {
                RetrievalHit h = hits.get(i);
                sys.append("[%d] 《%s》%s\n%s\n\n"
                        .formatted(i + 1, h.getDocTitle(),
                                h.anchor().isEmpty() ? "" : " " + h.anchor(),
                                truncate(h.getContent(), 600)));
            }
        } else {
            sys.append("\n本次没有检索到学生自己的资料。如果问题需要依据而你没有，"
                    + "请直接说明「这一点我没有找到你的课件支撑」，不要编造出处。\n");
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
