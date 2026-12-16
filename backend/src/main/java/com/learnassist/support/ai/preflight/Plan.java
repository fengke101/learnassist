package com.learnassist.support.ai.preflight;

import java.util.List;

/**
 * 生成前的回答计划。
 *
 * @param goal  这次要达成的目标（一句话）
 * @param steps 按执行顺序排列的步骤（1~4 步）
 */
public record Plan(String goal, List<Step> steps) {

    /**
     * @param title  步骤名（短）
     * @param detail 这一步具体做什么
     * @param tools  这一步预计要调用的工具名（只能来自已注册工具；没有则为空）
     */
    public record Step(String title, String detail, List<String> tools) {
    }
}
