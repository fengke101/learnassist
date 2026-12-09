-- =============================================================================
-- 修正 V9 里官方预设包的 scope
--
-- 对话预设的 scope 一律是 CHAT：PresetServiceImpl 的 list/market 都按它过滤。
-- V9 写成了 ALL，结果 7 个官方包进了库但一个都查不出来。
-- =============================================================================

UPDATE llm_preset
SET scope = 'CHAT'
WHERE is_system = TRUE
  AND scope = 'ALL'
  AND code IN ('phys-socratic', 'math-kaoyan', 'english-writing',
               'code-debug', 'concept-flash', 'lab-report', 'exam-sprint');
