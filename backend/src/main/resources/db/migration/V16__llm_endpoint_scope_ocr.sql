-- 「识图」等云端用途也复用模型配置表（llm_endpoint）：
-- 云端 OCR 模式直接选择这里配置好的识图端点，因此把 scope 的检查约束从 CHAT/EMBED/ASR 扩到包含 OCR。
ALTER TABLE llm_endpoint DROP CONSTRAINT IF EXISTS ck_endpoint_scope;
ALTER TABLE llm_endpoint ADD CONSTRAINT ck_endpoint_scope
    CHECK (scope IN ('CHAT', 'EMBED', 'ASR', 'OCR'));

COMMENT ON COLUMN llm_endpoint.scope IS '用途：CHAT 对话 / EMBED 向量 / ASR 语音 / OCR 识图';
