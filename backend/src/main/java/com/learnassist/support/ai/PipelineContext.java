package com.learnassist.support.ai;

import com.learnassist.support.ai.intent.Intent;
import com.learnassist.support.ai.preflight.Plan;
import com.learnassist.support.ai.prompt.AssembledPrompt;
import com.learnassist.support.ai.retrieve.RetrievalHit;
import com.learnassist.support.ai.tool.ToolAction;
import com.learnassist.support.llm.ResolvedEndpoint;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 贯穿整条管线��上下文。
 *
 * <p>每一段往里写自己的产出，下一段读。这样任何一段都能被单独替换或跳过。
 */
@Data
public class PipelineContext {

    /** 提问的用户 */
    private Long userId;

    /** 所属会话 */
    private Long conversationId;

    /** 当前生效的提问（预生成开启时是优化后的版本） */
    private String question;

    /** 学生这次说的原话（提示词优化前） */
    private String rawQuestion;

    /** 提示词优化后的提问；为空表示没有优化（失败或跳过预生成） */
    private String optimizedQuestion;

    /** 生成前的回答计划 */
    private Plan plan;

    /** 讨提示等场景跳过预生成（提示词优化 + 计划） */
    private boolean skipPreflight;

    /** 思考强度：AUTO / OFF / HIGH / MAX（对话页选择；AUTO 不传额外参数） */
    private String thinkingLevel;

    /** 本轮工具调用足迹（给前端展示与消息回放） */
    private List<ToolAction> toolTrace = new ArrayList<>();

    /** 本轮生成的产物（ai_artifact）id，助手消息落库后回填 message_id */
    private List<Long> artifactIds = new ArrayList<>();

    /** 浏览器端本地语义模型（MiniLM 384 维）算好的查询向量，embedding-mode=semantic 时使用 */
    private float[] queryVector;

    /** 最近几轮历史，格式 [(role, content)] */
    private List<HistoryTurn> history = new ArrayList<>();

    /** 本次使用的端点 */
    private ResolvedEndpoint endpoint;

    /* ---------- 各段产出 ---------- */

    private Intent intent;

    private List<RetrievalHit> hits = List.of();

    private HelpDecision decision;

    /** 预设强制指定的帮助强度，AUTO 表示交给规则链 */
    private String presetHelpLevel;

    /**
     * 用户在滑块上手动选的帮助强度。
     *
     * <p>null 表示没动过滑块，这时完全交给规则链判断；
     * 一旦用户选了，规则只能把帮助往更少的方向调，不能擅自加码。
     */
    private String userHelpLevel;

    /** 预设里用户写的提示词（角色与风格），不含保护段 */
    private String presetPrompt;

    /**
     * 干预规则参数，来自预设里 rules. 前缀的那些项。
     *
     * <p>比如 repeatAsk.threshold = 0.5 会让「反复问同一件事」更早被识别。
     * 空 map 表示这套预设没有调规则，用规则自带的默认值。
     */
    private java.util.Map<String, Object> ruleParams = java.util.Map.of();

    /** 预设名称，用于 help_event 的 reason */
    private String presetName;

    private AssembledPrompt prompt;

    // 统计
    private long startedAt = System.currentTimeMillis();

    private int promptTokens;

    private int completionTokens;

    /** 记录一次工具调用；产物 id 一并收进 artifactIds */
    public void addToolAction(ToolAction action) {
        if (action == null) {
            return;
        }
        toolTrace.add(action);
        if (action.artifactIds() != null) {
            artifactIds.addAll(action.artifactIds());
        }
    }

    @Data
    public static class HistoryTurn {
        private String role;
        private String content;

        public HistoryTurn() {
        }

        public HistoryTurn(String role, String content) {
            this.role = role;
            this.content = content;
        }
    }
}
