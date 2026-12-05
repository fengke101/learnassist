package com.learnassist.support.ai.intervention;

import com.learnassist.support.ai.HelpDecision;
import com.learnassist.support.ai.PipelineContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 规则链策略：按顺序问每条规则，第一条命中的生效。
 *
 * <p>全部不命中时兜底 L2——宁可可给提示，也不要直接甩答案。
 */
@Slf4j
@Component
public class RuleChainPolicy {

    private final List<InterventionRule> rules;

    public RuleChainPolicy(List<InterventionRule> rules) {
        this.rules = rules.stream().sorted((a, b) -> Integer.compare(a.order(), b.order())).toList();
        log.info("干预规则链已装配 {} 条：{}", this.rules.size(),
                this.rules.stream().map(r -> r.getClass().getSimpleName()).toList());
    }

    public HelpDecision decide(PipelineContext ctx) {
        for (InterventionRule rule : rules) {
            var hit = rule.evaluate(ctx);
            if (hit.isPresent()) {
                log.debug("干预命中规则 {}", rule.getClass().getSimpleName());
                return hit.get();
            }
        }
        return HelpDecision.of("L2", "FALLBACK", "先给你一点方向，剩下的自己想想看");
    }
}
