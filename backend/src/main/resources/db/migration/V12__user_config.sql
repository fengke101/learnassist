-- 用户级配置（覆盖全局 app_config 的同名键）
-- 语音识别 / 图片 OCR / 向量检索的处理方式与 ASR 端点改为按用户存，
-- 多用户在线部署时互不影响；用户没设过的键回退 app_config 的全局默认。
CREATE TABLE IF NOT EXISTS user_config (
    user_id     BIGINT       NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    config_key  VARCHAR(120) NOT NULL,
    value       JSONB,
    description VARCHAR(255),
    updated_at  TIMESTAMPTZ,
    PRIMARY KEY (user_id, config_key)
);

COMMENT ON TABLE user_config IS '按用户覆盖的配置（不存在的键回退 app_config 全局值）';
