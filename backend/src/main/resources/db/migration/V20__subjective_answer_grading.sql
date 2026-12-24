-- 主观题（简答/论述/算法）AI 判分记录：得分与评语
ALTER TABLE review_answer ADD COLUMN IF NOT EXISTS score INTEGER;
ALTER TABLE review_answer ADD COLUMN IF NOT EXISTS feedback TEXT;
