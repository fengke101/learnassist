package com.learnassist.support.ai.tool;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.learnassist.mapper.TodoItemMapper;
import com.learnassist.model.entity.TodoItem;
import com.learnassist.support.ai.PipelineContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/** 查看学生现有的待办，避免重复建立同样的任务。 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ListTodosTool implements AgentTool {

    private final TodoItemMapper todoItemMapper;

    @Override
    public String label() {
        return "查看待办清单";
    }

    @Override
    public ToolSpec spec() {
        return new ToolSpec("list_todos",
                "查看学生当前的学习待办（是否完成、截止时间）。建立新任务清单前先调用，避免重复。",
                Map.of("type", "object", "properties", Map.of()));
    }

    @Override
    public String execute(PipelineContext ctx, String arguments) {
        List<TodoItem> todos = todoItemMapper.selectList(Wrappers.<TodoItem>lambdaQuery()
                .eq(TodoItem::getUserId, ctx.getUserId())
                .orderByAsc(TodoItem::getDone)
                .orderByDesc(TodoItem::getCreatedAt)
                .last("limit 20"));
        if (todos.isEmpty()) {
            return "这个学生目前没有待办。";
        }
        long pending = todos.stream().filter(t -> !Boolean.TRUE.equals(t.getDone())).count();
        StringBuilder sb = new StringBuilder("学生的待办（共 ").append(todos.size())
                .append(" 条，未完成 ").append(pending).append(" 条）：\n");
        for (TodoItem t : todos) {
            sb.append(Boolean.TRUE.equals(t.getDone()) ? "- [x] " : "- [ ] ")
                    .append(t.getTitle() == null ? "" : t.getTitle());
            if (t.getDueAt() != null) {
                sb.append("（截止 ").append(t.getDueAt().toLocalDate()).append("）");
            }
            sb.append('\n');
        }
        return sb.toString();
    }
}
