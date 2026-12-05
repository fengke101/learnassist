package com.learnassist.support.ai.intervention.rule;

import com.learnassist.support.ai.HelpDecision;
import com.learnassist.support.ai.PipelineContext;
import com.learnassist.support.ai.intent.Intent;
import com.learnassist.support.ai.intervention.InterventionRule;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * 第一次问、且是正常学习求助 → L1 直接解答。
 *
 * <p>第一次就压着不给答案会劝退用户。节制的前提是"已经给过机会"。
 */
@Component
@Order(30)
public class FirstAskRule implements InterventionRule {

    @Override
    public int order() {
        return 30;
    }

    @Override
    public Optional<HelpDecision> evaluate(PipelineContext ctx) {
        boolean firstTime = ctx.getHistory().stream()
                .noneMatch(t -> "USER".equals(t.getRole()));
        if (firstTime && ctx.getIntent() == Intent.STUDY_HELP) {
            return Optional.of(HelpDecision.of("L1", "FIRST_ASK",
                    "第一次问这个，先讲清楚"));
        }
        return Optional.empty();
    }
}
