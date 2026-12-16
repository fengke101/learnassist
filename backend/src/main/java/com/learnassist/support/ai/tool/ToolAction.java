package com.learnassist.support.ai.tool;

import java.util.List;

/**
 * 一次工具调用在消息上的足迹（用于消息回放与前端展示）。
 *
 * @param name        工具名
 * @param label       给用户看的中文标签
 * @param summary     一句话结果（例如「已创建 3 条学习任务：…」）
 * @param artifactIds 这次调用生成的产物 id（没有则为空）
 * @param ok          这次调用是否成功（false 时前端显示 ✕ 而不是 ✓）
 */
public record ToolAction(String name, String label, String summary, List<Long> artifactIds, boolean ok) {

    public ToolAction(String name, String label, String summary, List<Long> artifactIds) {
        this(name, label, summary, artifactIds, true);
    }

    public ToolAction(String name, String label, String summary) {
        this(name, label, summary, List.of(), true);
    }

    /** 失败足迹：没有产物，前端标成 ✕ */
    public static ToolAction fail(String name, String label, String summary) {
        return new ToolAction(name, label, summary, List.of(), false);
    }
}
