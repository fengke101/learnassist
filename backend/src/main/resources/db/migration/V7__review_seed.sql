-- =============================================================================
-- 复习项与题目种子
--
-- 题目的自动生成（LLM 基于 chunk 出题）留待后续，先用固定题目把答题链路跑通。
-- 全部挂在 demo 用户（id=1）下，新注册用户看不到。
-- =============================================================================

INSERT INTO review_item (user_id, subject, name, mastery, review_count, due_at)
VALUES
    (1, '操统', '时间片轮转调度', 45, 1, now()),
    (1, '操统', '进程状态转换',   38, 0, now()),
    (1, '计网', 'TCP 三次握手',   72, 2, now())
ON CONFLICT DO NOTHING;

-- 题目：按名称找 review_item，避免依赖固定 id
INSERT INTO review_question (review_item_id, stem, correct_key, explanation)
SELECT r.id,
       '时间片轮转调度中，时间片设置过大会导致什么后果？',
       'B',
       '时间片过大时，多数进程能在一个时间片内跑完，RR 就退化成先来先服务（FCFS），'
       '交互式进程的响应时间优势消失。'
FROM review_item r
WHERE r.user_id = 1 AND r.name = '时间片轮转调度'
  AND NOT EXISTS (SELECT 1 FROM review_question q WHERE q.review_item_id = r.id);

INSERT INTO review_option (question_id, option_key, content, seq)
SELECT q.id, v.k, v.c, v.s
FROM review_question q
JOIN (VALUES
    ('A', '系统吞吐量显著下降', 1),
    ('B', '退化为先来先服务（FCFS）', 2),
    ('C', '上下文切换开销增大', 3),
    ('D', '进程无法进入就绪态', 4)
) AS v(k, c, s) ON TRUE
WHERE q.stem LIKE '时间片轮转调度%'
  AND NOT EXISTS (SELECT 1 FROM review_option o WHERE o.question_id = q.id);

INSERT INTO review_question (review_item_id, stem, correct_key, explanation)
SELECT r.id,
       '进程处于阻塞态时，能否直接转为运行态？',
       'C',
       '不能。阻塞态必须先转为就绪态进入就绪队列，再由调度器选中才能运行。'
FROM review_item r
WHERE r.user_id = 1 AND r.name = '进程状态转换'
  AND NOT EXISTS (SELECT 1 FROM review_question q WHERE q.review_item_id = r.id);

INSERT INTO review_option (question_id, option_key, content, seq)
SELECT q.id, v.k, v.c, v.s
FROM review_question q
JOIN (VALUES
    ('A', '能，只要 CPU 空闲', 1),
    ('B', '能，只要优先级足够高', 2),
    ('C', '不能，必须先回到就绪态', 3),
    ('D', '不能，必须等待进程结束', 4)
) AS v(k, c, s) ON TRUE
WHERE q.stem LIKE '进程处于阻塞态%'
  AND NOT EXISTS (SELECT 1 FROM review_option o WHERE o.question_id = q.id);
