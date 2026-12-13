package com.learnassist.service.impl;

import com.learnassist.mapper.AppConfigMapper;
import com.learnassist.model.entity.AppConfig;
import com.learnassist.service.AppConfigService;
import lombok.RequiredArgsConstructor;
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
@Service
@RequiredArgsConstructor
public class AppConfigServiceImpl implements AppConfigService {

    /** jsonb 对象里存实际值的那一层 */
    private static final String VALUE_FIELD = "value";

    private final AppConfigMapper appConfigMapper;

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
}
