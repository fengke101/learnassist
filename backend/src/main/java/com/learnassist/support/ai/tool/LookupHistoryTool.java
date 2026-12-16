package com.learnassist.support.ai.tool;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.learnassist.mapper.MessageMapper;
import com.learnassist.model.entity.Message;
import com.learnassist.support.ai.PipelineContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 翻这个会话里学生问过的全部问题。
 *
 * <p>提示词里只带了最近几轮历史；当学生说「我之前问过…」而最近几轮又没有时，
 * 模型可以调这个工具往前翻，而不是回答"我不记得你问过"。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LookupHistoryTool implements AgentTool {

    private static final int MAX_ASK = 20;

    private final MessageMapper messageMapper;

    @Override
    public String label() {
        return "回看历史提问";
    }

    @Override
    public ToolSpec spec() {
        return new ToolSpec("lookup_history",
                "翻看本次对话里学生问过的全部问题（不受提示词里仅保留最近几轮的限制）。"
                        + "当学生提到「我之前问过」「上次那个」但你手头没有时调用。",
                java.util.Map.of("type", "object", "properties", java.util.Map.of()));
    }

    @Override
    public String execute(PipelineContext ctx, String arguments) {
        Long convId = ctx.getConversationId();
        if (convId == null) {
            return "当前没有会话上下文，无法翻看历史。";
        }

        List<Message> asks = messageMapper.selectList(Wrappers.<Message>lambdaQuery()
                .eq(Message::getConversationId, convId)
                .eq(Message::getRole, "USER")
                .orderByDesc(Message::getId)
                .last("limit " + MAX_ASK));

        if (asks.isEmpty()) {
            return "本次对话里这是第一个问题，还没有历史。";
        }

        StringBuilder sb = new StringBuilder("本次对话里学生问过的 ")
                .append(asks.size()).append(" 个问题（从新到旧）：\n");
        for (Message m : asks) {
            String c = m.getContent() == null ? "" : m.getContent().replaceAll("\\s+", " ").trim();
            sb.append("- ").append(c.length() > 60 ? c.substring(0, 60) + "…" : c).append('\n');
        }
        return sb.toString();
    }
}
