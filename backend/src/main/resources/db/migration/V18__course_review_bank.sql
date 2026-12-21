-- =============================================================================
-- 课程实装 + 按课程复习 + 动态题库
--
-- 课程（course）由三部分组成：
--   · 资料组：document.course_id（V1 已有）
--   · 对话组：conversation.course_id（本次新增）
--   · 题库：  review_item.course_id（本次新增，复习项/题目由课程资料 AI 生成）
--
-- review_question.origin：GENERATED = 由大模型根据资料生成；SEED = 早期演示种子里的固定题。
-- 旧题统一标为 SEED，首次作答/取题时会按关联知识块重新用模型出题（生成失败才退回旧题兜底）。
-- =============================================================================

ALTER TABLE conversation
    ADD COLUMN IF NOT EXISTS course_id BIGINT REFERENCES course(id) ON DELETE SET NULL;
CREATE INDEX IF NOT EXISTS idx_conv_course ON conversation (user_id, course_id);

ALTER TABLE review_item
    ADD COLUMN IF NOT EXISTS course_id BIGINT REFERENCES course(id) ON DELETE SET NULL;
CREATE INDEX IF NOT EXISTS idx_review_course ON review_item (user_id, course_id);

ALTER TABLE review_question
    ADD COLUMN IF NOT EXISTS origin VARCHAR(16) NOT NULL DEFAULT 'GENERATED';
COMMENT ON COLUMN review_question.origin IS 'GENERATED=模型按资料生成（可换一题）；SEED=早期固定演示题（取题时优先重新生成）';
UPDATE review_question SET origin = 'SEED';

-- 已有归属的文档：把它的复习项带回同一门课程；带来源文档的对话也归入该课程
UPDATE review_item r
SET course_id = d.course_id
FROM document d
WHERE r.document_id = d.id AND r.course_id IS NULL AND d.course_id IS NOT NULL;

UPDATE conversation c
SET course_id = d.course_id
FROM document d
WHERE c.source_document_id = d.id AND c.course_id IS NULL AND d.course_id IS NOT NULL;
