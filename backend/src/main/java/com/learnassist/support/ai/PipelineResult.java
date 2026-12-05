package com.learnassist.support.ai;

import com.learnassist.support.ai.cite.Citation;

import java.util.List;

/**
 * 一次管线运行的产出。
 *
 * @param answer      完整回答文本
 * @param citations   引用到的资料
 * @param decision    干预决策
 * @param promptTokens 输入 token
 * @param completionTokens 输出 token
 * @param latencyMs   总耗时
 */
public record PipelineResult(
        String answer,
        List<Citation> citations,
        HelpDecision decision,
        int promptTokens,
        int completionTokens,
        int latencyMs
) {
}
