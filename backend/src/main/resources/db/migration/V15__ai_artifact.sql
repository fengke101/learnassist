-- AI 生成的学习产物（文件 / 文档总结 / 练习卷）。与用户上传的 document 分开存，避免 AI 自己写的内容回流成检索资料。
CREATE TABLE IF NOT EXISTS ai_artifact (
    id              BIGSERIAL       PRIMARY KEY,
    user_id         BIGINT          NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    conversation_id BIGINT          REFERENCES conversation(id) ON DELETE SET NULL,
    message_id      BIGINT          REFERENCES message(id) ON DELETE SET NULL,
    kind            VARCHAR(24)     NOT NULL,
    title           VARCHAR(255)    NOT NULL,
    format          VARCHAR(12)     NOT NULL DEFAULT 'md',
    content         TEXT            NOT NULL,
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_ai_artifact_user ON ai_artifact(user_id);
CREATE INDEX IF NOT EXISTS idx_ai_artifact_message ON ai_artifact(message_id);

COMMENT ON COLUMN ai_artifact.kind IS 'file（模型写的文件）/ summary（文档提炼）/ quiz（练习卷）';
COMMENT ON COLUMN ai_artifact.format IS 'md / txt';
