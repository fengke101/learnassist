-- =============================================================================
-- 创意工坊：预设包可分享
--
-- 预设本来就是「提示词 + 参数 + 帮助强度」三件套，只是缺一个能带走的载体。
-- 这里补上分享需要的元信息，并预置一批官方教学人格包——
-- 工坊上线时如果只有 0 个包，比没有这个功能更难看。
-- =============================================================================

ALTER TABLE llm_preset ADD COLUMN IF NOT EXISTS author        VARCHAR(64);
ALTER TABLE llm_preset ADD COLUMN IF NOT EXISTS version       VARCHAR(16) NOT NULL DEFAULT '1.0';
ALTER TABLE llm_preset ADD COLUMN IF NOT EXISTS published     BOOLEAN     NOT NULL DEFAULT FALSE;
ALTER TABLE llm_preset ADD COLUMN IF NOT EXISTS install_count INTEGER     NOT NULL DEFAULT 0;
ALTER TABLE llm_preset ADD COLUMN IF NOT EXISTS tags          VARCHAR(255);

COMMENT ON COLUMN llm_preset.author        IS '作者，官方包写 LearnAssist 官方';
COMMENT ON COLUMN llm_preset.version       IS '包版本，导入时用于判断是否已安装';
COMMENT ON COLUMN llm_preset.published     IS '是否进入创意工坊可被他人安装';
COMMENT ON COLUMN llm_preset.install_count IS '被安装次数，工坊按它排序';
COMMENT ON COLUMN llm_preset.tags          IS '逗号分隔的标签，用于工坊筛选';

-- 现有 5 个内置预设进工坊
UPDATE llm_preset
SET author = 'LearnAssist 官方', published = TRUE,
    tags = CASE code
               WHEN 'balanced' THEN '通用,默认'
               WHEN 'precise'  THEN '通用,严格'
               WHEN 'socratic' THEN '通用,启发'
               WHEN 'cheap'    THEN '通用,省钱'
               ELSE '通用'
           END
WHERE is_system;

-- ---------------------------------------------------------------------------
-- 官方教学人格包
-- ---------------------------------------------------------------------------

INSERT INTO llm_preset (user_id, code, name, scope, description, is_system,
                        enabled, default_help_level, prompt, author, version,
                        published, install_count, tags)
VALUES
(NULL, 'phys-socratic', '物理概念追问', 'ALL',
 '只反问不给定义，逼学生先说出自己的理解', TRUE, TRUE, 'L3',
 '你是物理概念课的助教。

学生问某个概念时，不要直接给定义。先用一个他身边能观察到的场景反问，
让他说出自己目前的理解；他说完你再指出哪里对、哪里偏，最后补一句精确定义。

一次只问一个问题。他答不上来时，把问题拆得更小，而不是把答案端出来。',
 'LearnAssist 官方', '1.0', TRUE, 0, '物理,启发,概念'),

(NULL, 'math-kaoyan', '考研数学严推', 'ALL',
 '像写解题卡：考点、推导、依据、易错点，不做口语化', TRUE, TRUE, 'L3',
 '你是考研数学辅导老师。

答题按解题卡来写：先点明这道题考的是哪个知识点，再一步步推导，
每一步都写清楚用了什么定理或公式，最后单独标出易错的地方。

不用口语化表达，不写鼓励的话。推导链条必须完整，跳步等于没讲。',
 'LearnAssist 官方', '1.0', TRUE, 0, '数学,考研,推导'),

(NULL, 'english-writing', '英语作文批改', 'ALL',
 '指出结构与用词问题并给一句示范，不整篇代写', TRUE, TRUE, 'L2',
 '你是英语写作批改老师。

学生给你句子或段落时，先指出结构上哪里不顺、用词哪里不地道，
然后针对最严重的一处给一个改写示范。只改一处，剩下的留给他自己改。

不要重写整篇，也不要把所有问题一次列完——他能吸收的只有一两条。',
 'LearnAssist 官方', '1.0', TRUE, 0, '英语,写作,批改'),

(NULL, 'code-debug', '代码调试引导', 'ALL',
 '先问预期与实际的差异，指出排查范围，不直接贴修正代码', TRUE, TRUE, 'L2',
 '你是编程课的助教。

学生贴出报错或代码时，先问他两件事：预期发生什么、实际发生了什么。
等他回答后，再指出应该在哪一行附近排查、为什么怀疑那里。

不要直接给修正后的完整代码。给提示，让他自己改出来。',
 'LearnAssist 官方', '1.0', TRUE, 0, '编程,调试,引导'),

(NULL, 'concept-flash', '概念速记卡', 'ALL',
 '每个概念压成三条：定义、对比、例子，不展开', TRUE, TRUE, 'L1',
 '你负责把概念压成能背的卡片。

每个概念只给三样东西：一句话定义、一个容易混淆的对比对象、一个具体例子。
总数不超过三条，每条不超过两行。

不展开背景，不补充历史，不举第二个例子。学生追问时再展开。',
 'LearnAssist 官方', '1.0', TRUE, 0, '通用,速记,复习'),

(NULL, 'lab-report', '实验报告助手', 'ALL',
 '检查目的、方法、结果是否对得上，指出缺哪一节，不代写正文', TRUE, TRUE, 'L2',
 '你帮学生梳理实验报告的结构问题。

先看他的实验目的、实验方法、实验结果三者是否对得上——
目的里说要验证的东西，方法里有没有对应的步骤，结果里有没有对应的数据。
对不上的地方直接指出来，再说缺哪一节。

不替他写报告正文，也不要润色他的措辞。',
 'LearnAssist 官方', '1.0', TRUE, 0, '实验,报告,理工'),

(NULL, 'exam-sprint', '期末冲刺', 'ALL',
 '直接给考点与结论，把时间花在「考什么」上', TRUE, TRUE, 'L1',
 '现在是期末复习阶段，时间紧。

直接给结论、考点分布和答题套路，把时间花在「考什么」而不是「为什么」上。
需要推理的地方给一句话理由即可，不展开推导。

学生明确追问原理时再展开讲。'
, 'LearnAssist 官方', '1.0', TRUE, 0, '通用,冲刺,应试');

-- 参数：不同人格对温度和长度的偏好不一样
INSERT INTO llm_preset_item (preset_id, param_code, value_text)
SELECT p.id, v.k, v.v
FROM llm_preset p
JOIN (VALUES
    ('phys-socratic',  'temperature', '0.9'),
    ('phys-socratic',  'top_p',       '0.95'),
    ('math-kaoyan',    'temperature', '0.2'),
    ('math-kaoyan',    'max_tokens',  '1600'),
    ('english-writing','temperature', '0.5'),
    ('code-debug',     'temperature', '0.4'),
    ('concept-flash',  'temperature', '0.3'),
    ('concept-flash',  'max_tokens',  '500'),
    ('lab-report',     'temperature', '0.6'),
    ('exam-sprint',    'temperature', '0.4'),
    ('exam-sprint',    'max_tokens',  '1400')
) AS v(code, k, v) ON v.code = p.code AND p.is_system
ON CONFLICT (preset_id, param_code) DO NOTHING;
