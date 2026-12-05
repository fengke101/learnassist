-- =============================================================================
-- 用真实厂商返回的模型名替换种子里的占位值
--
-- 2026-12 实测 DeepSeek /v1/models 返回：
--   deepseek-flash      （带 reasoning_content，推理模型）
--   deepseek-v4-pro
--
-- 旧的 deepseek-chat / deepseek-reasoner 已经调不通，留着只会让用户选到不可用的模型。
-- =============================================================================

-- 先把旧模型禁用而不是删除：可能已经有 llm_endpoint_model 引用它们
UPDATE llm_model m
SET enabled = false, updated_at = now()
FROM llm_provider p
WHERE m.provider_id = p.id
  AND p.code = 'deepseek'
  AND m.model_key IN ('deepseek-chat', 'deepseek-reasoner');

-- 插入真实模型
INSERT INTO llm_model (provider_id, model_key, display_name, scope, context_length, max_output_tokens, discoverable, enabled)
SELECT p.id, v.model_key, v.display_name, 'CHAT', v.ctx, v.max_out, TRUE, TRUE
FROM llm_provider p
JOIN (VALUES
    ('deepseek', 'deepseek-flash',   'DeepSeek Flash',   131072, 8192),
    ('deepseek', 'deepseek-v4-pro',  'DeepSeek V4 Pro',  131072, 8192)
) AS v(provider_code, model_key, display_name, ctx, max_out) ON p.code = v.provider_code
ON CONFLICT (provider_id, model_key) DO UPDATE
SET display_name = EXCLUDED.display_name,
    context_length = EXCLUDED.context_length,
    max_output_tokens = EXCLUDED.max_output_tokens,
    enabled = TRUE,
    updated_at = now();

-- 能力关联
INSERT INTO llm_model_capability (model_id, capability_id)
SELECT m.id, c.id
FROM llm_model m
JOIN (VALUES
    ('deepseek-flash',  'CHAT'),
    ('deepseek-flash',  'STREAM'),
    ('deepseek-v4-pro', 'CHAT'),
    ('deepseek-v4-pro', 'STREAM')
) AS v(model_key, cap_code) ON m.model_key = v.model_key
JOIN llm_capability c ON c.code = v.cap_code
ON CONFLICT DO NOTHING;
