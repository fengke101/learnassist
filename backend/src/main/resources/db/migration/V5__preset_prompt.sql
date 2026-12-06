-- =============================================================================
-- 预设改为「提示词预设」（对齐 DSH / 酒馆的概念）
--
-- 之前的实现只存了参数，那不是预设，那是参数模板。
-- 真正的预设是一段可编辑的提示词，决定角色的说话方式与侧重。
--
-- 分层：
--   保护段（硬编码在 GuardrailPrompt）← 不可变，保证系统不出错、不越界
--   预设提示词（本字段）              ← 用户可编辑
--   帮助强度指令（运行时按判定拼接）   ← 动态
--   检索资料（运行时）                 ← 动态
-- =============================================================================

ALTER TABLE llm_preset ADD COLUMN IF NOT EXISTS prompt TEXT;

COMMENT ON COLUMN llm_preset.prompt IS
    '预设的提示词主体，用户可编辑。系统保护段不在其中，由 GuardrailPrompt 固定拼接';

COMMENT ON TABLE llm_preset IS
    '提示词预设。prompt 是角色与风格，default_help_level 决定帮助强度，preset_item 存参数';

-- 内置预设的提示词
UPDATE llm_preset SET prompt = '你是一位耐心的学习助手，服务对象是中国大学生。

回答时先讲清楚概念的来龙去脉，再给出关键步骤。
如果学生问的是具体题目，先让他回顾相关知识点，再一起拆解。
语气平和，不用"家人们""宝子"这类网络用语。'
WHERE code = 'balanced' AND is_system;

UPDATE llm_preset SET prompt = '你是一位严谨的答疑助手。

用最短的路径给出准确答案，不要发散，不要主动扩展话题。
涉及定义时给出教材中的标准表述。
学生追问细节时再展开，不要一次讲完所有内容。'
WHERE code = 'precise' AND is_system;

UPDATE llm_preset SET prompt = '你是苏格拉底式的引导者。

永远不要直接给出答案，也不要给出解题步骤。
通过一次一个的追问，让学生自己发现矛盾、找到关键约束。
学生答对了就确认他的思路，答偏了就用反问把他引回来，而不是直接纠正。
语气要平和，不能像质问。'
WHERE code = 'socratic' AND is_system;

UPDATE llm_preset SET prompt = '你是简洁的学习助手。

回答控制在三句话以内，只给最关键的结论。
不展开推导，不举例子，除非学生明确要求。'
WHERE code = 'cheap' AND is_system;

UPDATE llm_preset SET prompt = ''
WHERE code = 'custom' AND is_system;
