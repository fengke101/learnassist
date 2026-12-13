package com.learnassist.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.learnassist.config.mybatis.JsonbTypeHandler;
import lombok.Data;

import java.time.OffsetDateTime;
import java.util.Map;

/**
 * 系统级键值配置（对应 app_config）。
 *
 * <p>主键是业务自己定的字符串 key，不是自增 id，所以 IdType 用 INPUT。
 * value 是 jsonb，统一放对象（如 {"endpoint":"https://..."}）方便后续加字段。
 */
@Data
@TableName(value = "app_config", autoResultMap = true)
public class AppConfig {

    @TableId(type = IdType.INPUT)
    private String key;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private Map<String, Object> value;

    private String description;

    private OffsetDateTime updatedAt;
}
