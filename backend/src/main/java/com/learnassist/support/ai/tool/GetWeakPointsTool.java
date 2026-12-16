package com.learnassist.support.ai.tool;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.learnassist.mapper.ReviewItemMapper;
import com.learnassist.model.entity.ReviewItem;
import com.learnassist.support.ai.PipelineContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/** 查看学生最薄弱的复习项：排复习计划、决定先讲什么时用。 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GetWeakPointsTool implements AgentTool {

    private final ReviewItemMapper reviewItemMapper;

    @Override
    public String label() {
        return "查看薄弱知识点";
    }

    @Override
    public ToolSpec spec() {
        return new ToolSpec("get_weak_points",
                "查看学生掌握度最低的复习项（概念名、掌握度 0-100、复习次数、到期时间）。制定复习计划、决定先讲什么时调用。",
                Map.of("type", "object", "properties", Map.of()));
    }

    @Override
    public String execute(PipelineContext ctx, String arguments) {
        List<ReviewItem> items = reviewItemMapper.selectList(Wrappers.<ReviewItem>lambdaQuery()
                .eq(ReviewItem::getUserId, ctx.getUserId())
                .orderByAsc(ReviewItem::getMastery)
                .last("limit 8"));
        if (items.isEmpty()) {
            return "这个学生还没有复习记录（没有已生成的知识点/复习项）。";
        }
        StringBuilder sb = new StringBuilder("掌握度最低的复习项（最多 8 条）：\n");
        for (ReviewItem it : items) {
            sb.append("- ").append(it.getName())
                    .append("：掌握度 ").append(it.getMastery() == null ? 0 : it.getMastery()).append("/100")
                    .append("，复习 ").append(it.getReviewCount() == null ? 0 : it.getReviewCount()).append(" 次");
            if (it.getDueAt() != null) {
                sb.append("，到期 ").append(it.getDueAt().toLocalDate());
            }
            if (it.getLastReviewedAt() != null) {
                sb.append("，上次复习 ").append(it.getLastReviewedAt().toLocalDate());
            }
            sb.append('\n');
        }
        return sb.toString();
    }
}
