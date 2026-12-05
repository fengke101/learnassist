package com.learnassist.support.ai.intervention;

import com.learnassist.support.ai.HelpDecision;
import com.learnassist.support.ai.PipelineContext;

import java.util.Optional;

/**
 * 干预规则。
 *
 * <p>按 order 从小到大执行，先命中先生效。
 * 新增规则只要写一个实现并标 @Component + @Order，规则链不用改。
 */
public interface InterventionRule {

    int order();

    /** 命中返回决策，不命中返回 empty */
    Optional<HelpDecision> evaluate(PipelineContext ctx);
}
