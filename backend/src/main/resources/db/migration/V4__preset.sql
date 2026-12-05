-- =============================================================================
-- 对话预设
--
-- 预设 = 一套对话行为配置（帮助强度 + 请求参数），【不含系统提示词】。
-- 系统提示词是产品语义的一部分，固定在 PromptAssembler 里，
-- 不允许用户改，否则「节制」这条产品线就不成立了。
--
-- is_system = TRUE 的内置预设只读，用户可以克隆成自己的再改。
-- =============================================================================

ALTER TABLE llm_preset
    ADD COLUMN IF NOT EXISTS default_help_level VARCHAR(8) NOT NULL DEFAULT 'AUTO';

COMMENT ON COLUMN llm_preset.default_help_level IS
    'AUTO 表示交给规则链判定；L1/L2/L3 表示强制使用该强度';

-- 内置预设补上帮助强度
UPDATE llm_preset SET default_help_level = 'L2' WHERE code = 'balanced' AND is_system;
UPDATE llm_preset SET default_help_level = 'L1' WHERE code = 'precise'  AND is_system;
UPDATE llm_preset SET default_help_level = 'L2' WHERE code = 'cheap'    AND is_system;

-- creative 改名成更贴切的「苏格拉底」并改成 L3
UPDATE llm_preset
SET code = 'socratic', name = '苏格拉底',
    description = '只反问，不给答案', default_help_level = 'L3'
WHERE code = 'creative' AND is_system
  AND NOT EXISTS (SELECT 1 FROM llm_preset p2 WHERE p2.code = 'socratic' AND p2.is_system);

-- 补一个「只提问不解答」的空预设，让用户有从零开始的入口
INSERT INTO llm_preset (user_id, code, name, scope, description, is_system, default_help_level)
VALUES (NULL, 'custom', '自定义', 'CHAT', '从空白开始，自己调参数', TRUE, 'AUTO')
ON CONFLICT DO NOTHING;
