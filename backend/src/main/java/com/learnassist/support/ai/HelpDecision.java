package com.learnassist.support.ai;

import lombok.Data;

/**
 * 干预决策：这次该给几级帮助，以及为什么。
 *
 * <p>reason 会被原样展示给用户（"这次只给提示，因为你已经问了三次"），
 * 所以措辞要对学生友好，不能写成日志。
 */
@Data
public class HelpDecision {

    /** L1 直接解答 / L2 给提示 / L3 引导 */
    private String level;

    /** 命中的规则标识，落库到 help_event.rule_hit */
    private String ruleHit;

    /** 给用户看的原因 */
    private String reason;

    /** 模型自评分数，规则判定时为空 */
    private Double modelScore;

    public static HelpDecision of(String level, String ruleHit, String reason) {
        HelpDecision d = new HelpDecision();
        d.setLevel(level);
        d.setRuleHit(ruleHit);
        d.setReason(reason);
        return d;
    }
}
