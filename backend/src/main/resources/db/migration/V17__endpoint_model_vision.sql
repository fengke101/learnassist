-- 同一个「链接」（llm_endpoint：baseUrl + apiKey）下可挂多个模型（llm_endpoint_model 多行）；
-- 这里给模型绑定加视觉标记：标记为 TRUE 的模型可直接识图（云端图片文字识别可选它直接读图）。
ALTER TABLE llm_endpoint_model ADD COLUMN IF NOT EXISTS vision BOOLEAN NOT NULL DEFAULT FALSE;

COMMENT ON COLUMN llm_endpoint_model.vision IS
'该模型支持直接识图（视觉多模态）；供设置页「图片文字识别·云端」选用视觉模型直接读完文字';

-- 已知能力字典里的视觉模型（如 gpt-4o / gpt-4o-mini）回填
UPDATE llm_endpoint_model em
SET vision = TRUE
FROM llm_model_capability mc
JOIN llm_capability c ON c.id = mc.capability_id
WHERE em.model_id = mc.model_id
  AND c.code = 'VISION';
