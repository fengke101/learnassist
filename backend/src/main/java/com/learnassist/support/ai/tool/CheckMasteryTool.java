package com.learnassist.support.ai.tool;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.learnassist.mapper.ReviewItemMapper;
import com.learnassist.model.entity.ReviewItem;
import com.learnassist.support.ai.PipelineContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 查这个学生对某个概念的掌握情况。
 *
 * <p>干预规则链目前只能看对话历史，看不到复习数据。接上这个工具后，
 * 模型才能说出「这个概念你上次复习没答对」——而不是空泛地鼓励。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CheckMasteryTool implements AgentTool {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final ReviewItemMapper reviewItemMapper;

    @Override
    public String label() {
        return "核对复习记录";
    }

    @Override
    public ToolSpec spec() {
        return ToolSpec.ofStringArg(
                "check_mastery",
                "查询这个学生对某个概念的复习记录与掌握程度。当你想判断该多给帮助还是少给、"
                        + "或者想提醒他某处薄弱时调用。",
                "concept", "概念名，例如「时间片轮转」");
    }

    @Override
    public String execute(PipelineContext ctx, String arguments) {
        String concept = readConcept(arguments);
        if (concept.isBlank()) {
            return "没有提供概念名";
        }

        List<ReviewItem> items = reviewItemMapper.selectList(Wrappers.<ReviewItem>lambdaQuery()
                .eq(ReviewItem::getUserId, ctx.getUserId())
                .like(ReviewItem::getName, concept)
                .orderByAsc(ReviewItem::getMastery)
                .last("limit 5"));

        if (items.isEmpty()) {
            return "这个学生还没有关于「" + concept + "」的复习记录，也就说明这个概念他可能还没练过。";
        }

        StringBuilder sb = new StringBuilder("关于「" + concept + "」的复习记录：\n");
        for (ReviewItem it : items) {
            int mastery = it.getMastery() == null ? 0 : it.getMastery();
            sb.append("- ").append(it.getName())
              .append("：掌握度 ").append(mastery).append("/100")
              .append("，复习 ").append(it.getReviewCount() == null ? 0 : it.getReviewCount()).append(" 次");
            if (it.getLastReviewedAt() != null) {
                sb.append("，上次 ").append(it.getLastReviewedAt().toLocalDate());
            }
            sb.append('\n');
        }
        int lowest = items.get(0).getMastery() == null ? 0 : items.get(0).getMastery();
        if (lowest < 60) {
            sb.append("其中最低的一项掌握度只有 ").append(lowest)
              .append("，说明这里确实没吃透，值得多花点时间。\n");
        }
        return sb.toString();
    }

    private String readConcept(String arguments) {
        try {
            JsonNode node = MAPPER.readTree(arguments == null ? "{}" : arguments);
            return node.path("concept").asText("").trim();
        } catch (Exception e) {
            return arguments == null ? "" : arguments.trim();
        }
    }
}
