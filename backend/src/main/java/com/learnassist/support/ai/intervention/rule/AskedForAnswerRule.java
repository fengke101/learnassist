package com.learnassist.support.ai.intervention.rule;

import com.learnassist.support.ai.HelpDecision;
import com.learnassist.support.ai.PipelineContext;
import com.learnassist.support.ai.intent.Intent;
import com.learnassist.support.ai.intervention.InterventionRule;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * 用户明确要答案时，尊重他——直接给，但记一笔。
 */
@Component
@Order(10)
public class AskedForAnswerRule implements InterventionRule {

    @Override
    public int order() {
        return 10;
    }

    @Override
    public Optional<HelpDecision> evaluate(PipelineContext ctx) {
        if (ctx.getIntent() == Intent.DIRECT_ANSWER) {
            return Optional.of(HelpDecision.of("L1", "ASKED_FOR_ANSWER",
                    "你明确要答案，这次直接给"));
        }
        return Optional.empty();
    }
}
