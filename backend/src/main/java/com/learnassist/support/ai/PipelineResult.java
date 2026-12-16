package com.learnassist.support.ai;

import com.learnassist.support.ai.cite.Citation;
import com.learnassist.support.ai.preflight.Plan;
import com.learnassist.support.ai.tool.ToolAction;

import java.util.List;

/**
 * 一次管线运行的产出。
 *
 * @param answer          完整回答文本
 * @param citations       引用到的资料
 * @param decision        干预决策
 * @param promptTokens    输入 token（累计）
 * @param completionTokens 输出 token（累计）
 * @param latencyMs       总耗时
 * @param optimizedPrompt 提示词优化后的提问（未优化为 null）
 * @param plan            生成前的回答计划（跳过预生成时为 null）
 * @param toolTrace       本轮工具调用足迹
 * @param artifactIds     本轮生成的产物 id（ai_artifact）
 */
public record PipelineResult(
        String answer,
        List<Citation> citations,
        HelpDecision decision,
        int promptTokens,
        int completionTokens,
        int latencyMs,
        String optimizedPrompt,
        Plan plan,
        List<ToolAction> toolTrace,
        List<Long> artifactIds
) {
}
