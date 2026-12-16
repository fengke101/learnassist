package com.learnassist.support.ai.tool;

import com.learnassist.support.ai.PipelineContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 工具注册表。
 *
 * <p>新增一个工具 = 写一个 {@code @Component implements AgentTool}，这里自动收，
 * 不用改任何调用方——和干预规则链是同一个思路。
 */
@Slf4j
@Component
public class ToolRegistry {

    private final Map<String, AgentTool> tools;

    public ToolRegistry(List<AgentTool> tools) {
        this.tools = tools.stream().collect(Collectors.toMap(
                t -> t.spec().name(), Function.identity(), (a, b) -> a));
        log.info("工具层已装配 {} 个：{}", this.tools.size(), this.tools.keySet());
    }

    public boolean isEmpty() {
        return tools.isEmpty();
    }

    public List<ToolSpec> specs() {
        return tools.values().stream().map(AgentTool::spec).toList();
    }

    public boolean has(String name) {
        return name != null && tools.containsKey(name);
    }

    /** 工具的中文标签；未知工具退回工具名 */
    public String labelOf(String name) {
        AgentTool tool = name == null ? null : tools.get(name);
        return tool == null ? String.valueOf(name) : tool.label();
    }

    /**
     * 执行一次工具调用。
     *
     * <p>任何异常都吞掉转成一句给模型看的说明——工具炸了不该让整轮对话挂掉，
     * 模型拿到"这次查询失败了"还能继续回答，比直接 500 有用。
     */
    public ToolResult execute(ToolCall call, PipelineContext ctx) {
        AgentTool tool = tools.get(call.name());
        if (tool == null) {
            log.warn("模型调用了未注册的工具：{}", call.name());
            return new ToolResult(call.id(), "没有名为 " + call.name() + " 的工具");
        }
        try {
            String content = tool.execute(ctx, call.arguments());
            log.info("工具 {} 执行完成，返回 {} 字符", call.name(),
                    content == null ? 0 : content.length());
            return new ToolResult(call.id(),
                    content == null || content.isBlank() ? "（工具没有返回内容）" : content);
        } catch (Exception e) {
            log.warn("工具 {} 执行失败：{}", call.name(), e.getMessage());
            return new ToolResult(call.id(), "工具执行失败：" + e.getMessage());
        }
    }
}
