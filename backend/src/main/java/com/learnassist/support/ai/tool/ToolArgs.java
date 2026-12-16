package com.learnassist.support.ai.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** 工具参数解析小助手：模型给的 JSON 经常不规整，解析失败返回空对象让工具走「没给参数」分支。 */
public final class ToolArgs {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private ToolArgs() {
    }

    public static JsonNode parse(String arguments) {
        try {
            return MAPPER.readTree(arguments == null || arguments.isBlank() ? "{}" : arguments);
        } catch (Exception e) {
            return MAPPER.createObjectNode();
        }
    }

    public static String text(JsonNode node, String field) {
        return node == null ? "" : node.path(field).asText("").trim();
    }

    /** 数字或数字字符串；否则返回 null */
    public static Long longVal(JsonNode node, String field) {
        if (node == null || !node.has(field)) {
            return null;
        }
        JsonNode n = node.get(field);
        if (n.isNumber()) {
            return n.asLong();
        }
        if (n.isTextual()) {
            try {
                return Long.parseLong(n.asText().trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    public static String oneLine(String s) {
        return s == null ? "" : s.replaceAll("\\s+", " ").trim();
    }

    public static String cut(String s, int max) {
        if (s == null) {
            return "";
        }
        String t = s.trim();
        return t.length() <= max ? t : t.substring(0, max);
    }
}
