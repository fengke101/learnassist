package com.learnassist.support.ai.tool;

import java.util.List;

/**
 * 一次工具调用在消息上的足迹（用于消息回放与前端展示）。
 *
 * @param name        工具名
 * @param label       给用户看的中文标签
 * @param summary     一句话结果（例如「已创建 3 条学习任务：…」）
 * @param artifactIds 这次调用生成的产物 id（没有则为空）
 */
public record ToolAction(String name, String label, String summary, List<Long> artifactIds) {

    public ToolAction(String name, String label, String summary) {
        this(name, label, summary, List.of());
    }
}
