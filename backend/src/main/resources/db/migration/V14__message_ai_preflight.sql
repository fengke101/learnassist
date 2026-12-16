-- AI 预生成阶段（提示词优化 + 回答计划）与工具调用足迹落库，供消息回放与前端展示。
ALTER TABLE message ADD COLUMN IF NOT EXISTS optimized_prompt TEXT;
ALTER TABLE message ADD COLUMN IF NOT EXISTS plan_json JSONB;
ALTER TABLE message ADD COLUMN IF NOT EXISTS tool_trace JSONB;

COMMENT ON COLUMN message.optimized_prompt IS
'学生原话经提示词优化后的提问；为空表示使用原话（讨提示等跳过预生成的场景）';
COMMENT ON COLUMN message.plan_json IS
'生成前的回答计划：{goal, steps:[{title, detail, tools}]}';
COMMENT ON COLUMN message.tool_trace IS
'本轮工具调用足迹：[{name, label, summary, artifactIds}]';
