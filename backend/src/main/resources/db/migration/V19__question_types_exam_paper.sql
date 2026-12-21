-- =============================================================================
-- 多题型 + 出卷（试卷，可选参考试卷）
-- =============================================================================

-- 题型：SINGLE 单选 / MULTI 多选 / JUDGE 判断 / FILL 填空 / SHORT 简答（简答主要出现在试卷）
ALTER TABLE review_question ADD COLUMN IF NOT EXISTS type VARCHAR(16) NOT NULL DEFAULT 'SINGLE';
ALTER TABLE review_question ADD COLUMN IF NOT EXISTS answer_text TEXT;
COMMENT ON COLUMN review_question.type IS 'SINGLE=单选 MULTI=多选 JUDGE=判断 FILL=填空 SHORT=简答（题库/复习为前四类客观题；试卷含简答）';
COMMENT ON COLUMN review_question.answer_text IS '填空/简答的参考答案（填空可用 | 分隔可接受写法）；选择题用 correct_key，判断题 correct_key A=对 B=错';

-- 作答：多选字母串（如 ABD）需要更宽；填空题用户输入存 answer_text
ALTER TABLE review_answer ALTER COLUMN chosen_key TYPE VARCHAR(32);
ALTER TABLE review_answer ADD COLUMN IF NOT EXISTS answer_text TEXT;
COMMENT ON COLUMN review_answer.answer_text IS '文本作答（填空题）的原始输入；选择题/多选题把选项字母串放在 chosen_key';

-- 试卷（出卷）：可选参考试卷；Markdown 正文与答案解析分开存，结构化题目与蓝图存 JSONB
CREATE TABLE IF NOT EXISTS exam_paper (
    id              BIGSERIAL       PRIMARY KEY,
    user_id         BIGINT          NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    course_id       BIGINT          REFERENCES course(id) ON DELETE SET NULL,
    title           VARCHAR(255)    NOT NULL,
    reference_title VARCHAR(255),
    blueprint       JSONB           NOT NULL DEFAULT '{}'::jsonb,
    paper_json      JSONB           NOT NULL DEFAULT '{}'::jsonb,
    content         TEXT            NOT NULL,
    answer_content  TEXT            NOT NULL,
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_exam_paper_user ON exam_paper (user_id, created_at DESC);
COMMENT ON TABLE exam_paper IS 'AI 生成的试卷（可按课程资料出卷，可选参考试卷模仿题型/难度/风格）';
COMMENT ON COLUMN exam_paper.blueprint IS '出卷配置与统计：typeCounts/durationMinutes/questionCount/totalScore/failed/referenceUsed';
COMMENT ON COLUMN exam_paper.paper_json IS '结构化题目：{sections:[{type,label,score,questions:[...]}]}';
