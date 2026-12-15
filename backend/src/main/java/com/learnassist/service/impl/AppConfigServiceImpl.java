package com.learnassist.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.learnassist.mapper.AppConfigMapper;
import com.learnassist.mapper.UserConfigMapper;
import com.learnassist.model.entity.AppConfig;
import com.learnassist.service.AppConfigService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * app_config 的薄封装。
 *
 * <p>所有配置值都包在 jsonb 对象的一个字段里（当前用 {@link #VALUE_FIELD}），
 * 这样将来同一个 key 要加「上次修改人」之类的字段不用改表。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AppConfigServiceImpl implements AppConfigService {

    /** jsonb 对象里存实际值的那一层 */
    private static final String VALUE_FIELD = "value";

    private static final ObjectMapper JSON = new ObjectMapper();

    private final AppConfigMapper appConfigMapper;
    private final UserConfigMapper userConfigMapper;

    @Override
    public String getString(String key) {
        if (key == null || key.isBlank()) {
            return null;
        }
        AppConfig row = appConfigMapper.selectById(key);
        if (row == null || row.getValue() == null) {
            return null;
        }
        Object v = row.getValue().get(VALUE_FIELD);
        return v == null ? null : String.valueOf(v);
    }

    @Override
    public void putString(String key, String value, String description) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put(VALUE_FIELD, value == null ? "" : value);

        AppConfig row = new AppConfig();
        row.setKey(key);
        row.setValue(payload);
        row.setDescription(description);
        row.setUpdatedAt(OffsetDateTime.now());

        // 主键手工赋值，简单区分插入与更新，不依赖数据库 upsert 方言
        if (appConfigMapper.selectById(key) == null) {
            appConfigMapper.insert(row);
        } else {
            appConfigMapper.updateById(row);
        }
    }

    /* ==================== 用户级配置（user_config，覆盖全局） ==================== */

    @Override
    public String getString(String key, Long userId) {
        if (key == null || key.isBlank()) {
            return null;
        }
        if (userId != null) {
            String raw = userConfigMapper.selectValueJson(userId, key);
            if (raw != null) {
                // 用户设过就用用户的（哪怕值是空串，也表示"该用户刻意留空"）
                return extractValue(raw, key);
            }
        }
        return getString(key);
    }

    @Override
    public void putString(String key, Long userId, String value, String description) {
        if (userId == null) {
            putString(key, value, description);
            return;
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put(VALUE_FIELD, value == null ? "" : value);
        try {
            userConfigMapper.upsert(userId, key, JSON.writeValueAsString(payload), description);
        } catch (Exception e) {
            throw new IllegalStateException("保存用户配置失败：" + e.getMessage(), e);
        }
    }

    /** user_config.value 是 {"value": ...} 的 jsonb，取出其中那一层 */
    private String extractValue(String json, String key) {
        try {
            JsonNode node = JSON.readTree(json);
            JsonNode v = node == null ? null : node.get(VALUE_FIELD);
            return v == null || v.isNull() ? null : v.asText();
        } catch (Exception e) {
            log.warn("user_config key={} 的 value 不是合法 JSON：{}", key, e.getMessage());
            return null;
        }
    }
}
