package com.learnassist.support.ai.tool;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 工具声明。按 OpenAI function calling 的结构组织，直接塞进请求的 tools 字段。
 *
 * <p>为什么不自己发明格式：几乎所有 OpenAI 兼容厂商都认这一套，
 * 换成别家时不用改工具层，只改适配器。
 */
public record ToolSpec(String name, String description, Map<String, Object> parameters) {

    /** 常见的「一个必填字符串参数」工具，省得每个工具手写一遍 schema */
    public static ToolSpec ofStringArg(String name, String description,
                                       String argName, String argDescription) {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put(argName, Map.of("type", "string", "description", argDescription));

        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", props);
        schema.put("required", List.of(argName));

        return new ToolSpec(name, description, schema);
    }

    /** 转成 OpenAI 的 tools 数组元素 */
    public Map<String, Object> toFunctionDefinition() {
        Map<String, Object> fn = new LinkedHashMap<>();
        fn.put("name", name);
        fn.put("description", description);
        fn.put("parameters", parameters);

        Map<String, Object> wrapper = new LinkedHashMap<>();
        wrapper.put("type", "function");
        wrapper.put("function", fn);
        return wrapper;
    }
}
