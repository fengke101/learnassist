package com.learnassist.support.ai;

import com.learnassist.support.ai.intent.Intent;
import com.learnassist.support.ai.prompt.AssembledPrompt;
import com.learnassist.support.ai.retrieve.RetrievalHit;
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

    /** 用户这次说的话 */
    private String question;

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

    /** 预设里用户写的提示词（角色与风格），不含保护段 */
    private String presetPrompt;

    /** 预设名称，用于 help_event 的 reason */
    private String presetName;

    private AssembledPrompt prompt;

    // 统计
    private long startedAt = System.currentTimeMillis();

    private int promptTokens;

    private int completionTokens;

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
