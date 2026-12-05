package com.learnassist.support.llm;

import com.learnassist.model.entity.LlmPresetItem;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 参数合并。
 *
 * <p>覆盖顺序（后者覆盖前者）：
 * <pre>
 *   model.defaultParams  →  endpoint.params  →  endpointModel.params  →  presetItem
 * </pre>
 *
 * <p>为什么单独一个类：这是纯函数逻辑，不碰数据库，可以脱离 Spring 直接单测。
 * 优先级写错一次就会导致"用户改了参数不生效"这种极难排查的问题。
 */
public final class ParamMerger {

    private ParamMerger() {
    }

    @SafeVarargs
    public static Map<String, Object> merge(Map<String, Object>... layers) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map<String, Object> layer : layers) {
            if (layer == null || layer.isEmpty()) {
                continue;
            }
            // 空字符串视为"没配"，避免前端清空输入框后把值覆盖成空串
            layer.forEach((k, v) -> {
                if (v != null && !(v instanceof String s && s.isBlank())) {
                    out.put(k, v);
                }
            });
        }
        return out;
    }

    /**
     * 把预设项转成参数 Map。
     *
     * <p>preset_item 的值统一存字符串，这里按内容推断类型：
     * "0.9" → 0.9，"true" → true，"{...}" 保持字符串（由调用方决定是否解析 JSON）。
     */
    public static Map<String, Object> fromPreset(List<LlmPresetItem> items) {
        if (items == null || items.isEmpty()) {
            return Map.of();
        }
        Map<String, Object> out = new LinkedHashMap<>();
        for (LlmPresetItem item : items) {
            if (item.getParamCode() == null || item.getParamCode().isBlank()) {
                continue;
            }
            out.put(item.getParamCode(), coerce(item.getValueText()));
        }
        return out;
    }

    /** 字符串值类型推断 */
    static Object coerce(String raw) {
        if (raw == null) {
            return null;
        }
        String v = raw.trim();
        if (v.isEmpty()) {
            return "";
        }
        if ("true".equalsIgnoreCase(v)) {
            return Boolean.TRUE;
        }
        if ("false".equalsIgnoreCase(v)) {
            return Boolean.FALSE;
        }
        // JSON 对象与数组原样保留，交给下游解析
        if ((v.startsWith("{") && v.endsWith("}")) || (v.startsWith("[") && v.endsWith("]"))) {
            return v;
        }
        try {
            if (v.contains(".")) {
                return Double.parseDouble(v);
            }
            return Long.parseLong(v);
        } catch (NumberFormatException ignored) {
            return v;
        }
    }

    /** 生成合并过程的可读描述，便于排查"为什么这个参数没生效" */
    public static String explain(Map<String, Object> model, Map<String, Object> endpoint,
                                 Map<String, Object> endpointModel, List<LlmPresetItem> preset) {
        List<String> parts = new ArrayList<>();
        parts.add("model=" + size(model));
        parts.add("endpoint=" + size(endpoint));
        parts.add("endpointModel=" + size(endpointModel));
        parts.add("preset=" + (preset == null ? 0 : preset.size()));
        return String.join(" < ", parts) + " → " + merge(model, endpoint, endpointModel,
                fromPreset(preset)).keySet();
    }

    private static int size(Map<String, Object> m) {
        return m == null ? 0 : m.size();
    }
}
