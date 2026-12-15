package com.learnassist.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * user_config：按用户覆盖的配置。
 *
 * <p>复合主键 (user_id, config_key)，用不上 MyBatis-Plus 的单主键封装，直接手写 SQL。
 * value 列是 jsonb，统一走 `::text` 读写（与 app_config 一样包一层 {"value": ...}）。
 */
@Mapper
public interface UserConfigMapper {

    /** 某用户某项配置的 jsonb 原文；用户没设过返回 null（由上层回退全局） */
    @Select("SELECT value::text FROM user_config WHERE user_id = #{userId} AND config_key = #{key}")
    String selectValueJson(@Param("userId") Long userId, @Param("key") String key);

    /** 插入或更新 */
    @Insert("""
            INSERT INTO user_config (user_id, config_key, value, description, updated_at)
            VALUES (#{userId}, #{key}, CAST(#{valueJson} AS jsonb), #{description}, now())
            ON CONFLICT (user_id, config_key) DO UPDATE
              SET value = EXCLUDED.value,
                  description = EXCLUDED.description,
                  updated_at = now()
            """)
    int upsert(@Param("userId") Long userId,
               @Param("key") String key,
               @Param("valueJson") String valueJson,
               @Param("description") String description);

    /** 清掉某用户的某项配置（回退全局默认） */
    @org.apache.ibatis.annotations.Delete(
            "DELETE FROM user_config WHERE user_id = #{userId} AND config_key = #{key}")
    int delete(@Param("userId") Long userId, @Param("key") String key);
}
