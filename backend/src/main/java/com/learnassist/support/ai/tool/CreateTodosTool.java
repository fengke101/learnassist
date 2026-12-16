package com.learnassist.support.ai.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.learnassist.mapper.TodoItemMapper;
import com.learnassist.model.entity.TodoItem;
import com.learnassist.support.ai.PipelineContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 建立学习任务清单（有副作用的工具）。
 *
 * <p>只写当前学生自己的 todo_item，单次最多 8 条，标题截到 100 字。
 * 每条任务都写 source（来自哪次对话），学生事后能分清是 AI 排的还是自己加的。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CreateTodosTool implements AgentTool {

    private static final int MAX_ITEMS = 8;

    private final TodoItemMapper todoItemMapper;

    @Override
    public String label() {
        return "建立学习任务";
    }

    @Override
    public ToolSpec spec() {
        Map<String, Object> itemProps = new LinkedHashMap<>();
        itemProps.put("title", Map.of("type", "string", "description", "任务内容，一句话（例：复习进程调度三种算法对比）"));
        itemProps.put("dueDays", Map.of("type", "integer", "description", "几天后到期，可选（1~30）"));
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("type", "object");
        item.put("properties", itemProps);
        item.put("required", List.of("title"));
        Map<String, Object> todos = new LinkedHashMap<>();
        todos.put("type", "array");
        todos.put("description", "要建立的学习任务列表（1~8 条）");
        todos.put("items", item);

        Map<String, Object> props = new LinkedHashMap<>();
        props.put("todos", todos);
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", props);
        schema.put("required", List.of("todos"));

        return new ToolSpec("create_todos",
                "给学生建立学习任务/待办清单（1~8 条，可带几天后到期）。学生说「帮我列个复习计划/任务清单/每天做什么」时调用。",
                schema);
    }

    @Override
    public String execute(PipelineContext ctx, String arguments) {
        JsonNode args = ToolArgs.parse(arguments);
        JsonNode arr = args.path("todos");
        List<String> created = new ArrayList<>();
        List<Long> ids = new ArrayList<>();
        String source = "学伴智能体" + (ctx.getConversationId() == null ? "" : " · 对话#" + ctx.getConversationId());
        OffsetDateTime now = OffsetDateTime.now();

        if (arr.isArray()) {
            for (JsonNode n : arr) {
                if (created.size() >= MAX_ITEMS) {
                    break;
                }
                String title;
                Integer dueDays = null;
                if (n.isTextual()) {
                    title = n.asText("").trim();
                } else {
                    title = n.path("title").asText("").trim();
                    JsonNode dd = n.path("dueDays");
                    if (dd.isNumber() || dd.isTextual()) {
                        try {
                            int v = Integer.parseInt(dd.asText().trim());
                            if (v >= 1 && v <= 30) {
                                dueDays = v;
                            }
                        } catch (NumberFormatException ignored) {
                            // dueDays 不是数字就忽略
                        }
                    }
                }
                if (title.isEmpty()) {
                    continue;
                }
                TodoItem t = new TodoItem();
                t.setUserId(ctx.getUserId());
                t.setTitle(ToolArgs.cut(title, 100));
                t.setDone(false);
                t.setSource(source);
                if (dueDays != null) {
                    t.setDueAt(now.plusDays(dueDays));
                }
                t.setCreatedAt(now);
                t.setUpdatedAt(now);
                todoItemMapper.insert(t);
                ids.add(t.getId());
                created.add(t.getTitle());
            }
        }

        if (created.isEmpty()) {
            ctx.addToolAction(ToolAction.fail("create_todos", label(), "没有可建立的任务（todos 为空）"));
            return "没有可建立的任务（todos 为空或格式不对）。请传入 todos 数组，每项含 title。";
        }

        String summary = "已建立 " + created.size() + " 条学习任务："
                + ToolArgs.cut(String.join("；", created), 90);
        ctx.addToolAction(new ToolAction("create_todos", label(), summary, List.of()));
        log.info("AI 为学生 #{} 建立 {} 条待办：{}", ctx.getUserId(), created.size(), ids);

        StringBuilder sb = new StringBuilder("已建立 ").append(created.size())
                .append(" 条学习待办（id：").append(ids).append("），学生可在首页/待办里看到：\n");
        int i = 1;
        for (String c : created) {
            sb.append(i++).append(". ").append(c).append('\n');
        }
        return sb.toString();
    }
}
