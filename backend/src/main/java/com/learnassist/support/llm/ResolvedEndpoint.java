package com.learnassist.support.llm;

import java.util.Collections;
import java.util.Map;

/**
 * 解析后的端点配置——参数合并的最终结果。
 *
 * <p>这个对象不对应任何数据库表，是纯 Java 值对象（轻量领域对象）。
 * 生成层拿到它就能直接构造模型客户端，不需要再查库。
 *
 * @param id          端点 id
 * @param providerCode 厂商 code，如 deepseek
 * @param protocol    协议族，决定用哪个适配器
 * @param baseUrl     接口地址
 * @param apiKey      解密后的明文 Key，只在内存中存在
 * @param modelKey    模型 id
 * @param scope       CHAT / EMBED / ASR
 * @param timeoutMs   超时
 * @param params      三层合并后的参数
 */
public record ResolvedEndpoint(
        Long id,
        String providerCode,
        String protocol,
        String baseUrl,
        String apiKey,
        String modelKey,
        String scope,
        int timeoutMs,
        String modelsPath,
        Map<String, Object> params
) {

    /** 取数值参数，缺失或类型不符时返回默认值 */
    public double num(String key, double fallback) {
        Object v = params.get(key);
        if (v instanceof Number n) {
            return n.doubleValue();
        }
        if (v instanceof String s) {
            try {
                return Double.parseDouble(s);
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    /** 取整型参数 */
    public int intVal(String key, int fallback) {
        return (int) num(key, fallback);
    }

    /** 取字符串参数 */
    public String str(String key, String fallback) {
        Object v = params.get(key);
        return v == null ? fallback : String.valueOf(v);
    }

    public boolean bool(String key, boolean fallback) {
        Object v = params.get(key);
        if (v instanceof Boolean b) {
            return b;
        }
        if (v instanceof String s) {
            return Boolean.parseBoolean(s);
        }
        return fallback;
    }

    /** 脱敏后的描述，用于日志 */
    public String describe() {
        String masked = apiKey == null || apiKey.length() < 8
                ? "****"
                : apiKey.substring(0, 3) + "****" + apiKey.substring(apiKey.length() - 4);
        return "endpoint#%d[%s/%s %s %s]".formatted(id, providerCode, protocol, modelKey, masked);
    }

    public static ResolvedEndpoint empty() {
        return new ResolvedEndpoint(null, null, null, null, null, null, null,
                60_000, "/models", Collections.emptyMap());
    }
}
