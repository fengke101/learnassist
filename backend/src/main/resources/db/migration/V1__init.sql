-- =============================================================================
-- LearnAssist 初始化脚本
-- 目标库：PostgreSQL 16 + pgvector
-- 设计原则：
--   1. 模型域完全元数据驱动 —— 新增厂商 / 模型 / 参数均不改表结构
--   2. 敏感字段（API Key）只存密文、IV、Tag 与掩码，不存明文
--   3. 层级参数覆盖：model.default_params < endpoint.params < endpoint_model.params
--   4. 阅读区锚点（页码 / 归一化 bbox / 音频毫秒）与正文同表，便于回跳
-- =============================================================================

CREATE EXTENSION IF NOT EXISTS vector;
CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- =============================================================================
-- 一、账号域
-- =============================================================================

CREATE TABLE app_user (
    id              BIGSERIAL       PRIMARY KEY,
    username        VARCHAR(64)     NOT NULL UNIQUE,
    email           VARCHAR(160),
    password_hash   VARCHAR(255)    NOT NULL,
    initials        VARCHAR(4),
    status          VARCHAR(16)     NOT NULL DEFAULT 'ACTIVE',
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ     NOT NULL DEFAULT now(),
    CONSTRAINT ck_user_status CHECK (status IN ('ACTIVE', 'DISABLED', 'DELETED'))
);

COMMENT ON TABLE app_user IS '用户。initials 供头像显示，不存头像文件';

CREATE TABLE auth_refresh_token (
    id              BIGSERIAL       PRIMARY KEY,
    user_id         BIGINT          NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    token_hash      VARCHAR(128)    NOT NULL UNIQUE,
    user_agent      VARCHAR(255),
    expires_at      TIMESTAMPTZ     NOT NULL,
    revoked_at      TIMESTAMPTZ,
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT now()
);

CREATE INDEX idx_refresh_user ON auth_refresh_token (user_id) WHERE revoked_at IS NULL;

COMMENT ON TABLE auth_refresh_token IS '刷新令牌。只存哈希，不存原值';

-- =============================================================================
-- 二、模型域（核心：元数据驱动 + 热插拔）
-- =============================================================================

-- 2.1 厂商：抽象基类。所有厂商共有的属性在这里，协议差异靠 protocol + options
CREATE TABLE llm_provider (
    id                  BIGSERIAL       PRIMARY KEY,
    code                VARCHAR(64)     NOT NULL UNIQUE,
    name                VARCHAR(128)    NOT NULL,
    protocol            VARCHAR(32)     NOT NULL,
    default_base_url    VARCHAR(512),
    auth_style          VARCHAR(32)     NOT NULL DEFAULT 'BEARER',
    models_path         VARCHAR(128)    NOT NULL DEFAULT '/models',
    chat_path           VARCHAR(128)    NOT NULL DEFAULT '/chat/completions',
    embed_path          VARCHAR(128)    NOT NULL DEFAULT '/embeddings',
    doc_url             VARCHAR(512),
    icon                VARCHAR(64),
    options             JSONB           NOT NULL DEFAULT '{}'::jsonb,
    enabled             BOOLEAN         NOT NULL DEFAULT TRUE,
    sort_order          INT             NOT NULL DEFAULT 0,
    created_at          TIMESTAMPTZ     NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ     NOT NULL DEFAULT now(),
    CONSTRAINT ck_provider_protocol CHECK (
        protocol IN ('OPENAI_COMPAT', 'ANTHROPIC', 'GEMINI', 'OLLAMA', 'CUSTOM')
    ),
    CONSTRAINT ck_provider_auth CHECK (
        auth_style IN ('BEARER', 'X_API_KEY', 'QUERY', 'NONE')
    )
);

COMMENT ON TABLE llm_provider IS '厂商（抽象基类）。新增厂商只需插一行，不改表结构';
COMMENT ON COLUMN llm_provider.protocol IS '协议族，决定用哪个适配器实现，等价于 OO 中的多态分派';
COMMENT ON COLUMN llm_provider.options IS '协议差异的扩展位，如 {"supportsSystemRole":true}';

-- 2.2 能力字典：模型能做什么由这里定义，加能力不改表
CREATE TABLE llm_capability (
    id              BIGSERIAL       PRIMARY KEY,
    code            VARCHAR(48)     NOT NULL UNIQUE,
    name            VARCHAR(64)     NOT NULL,
    category        VARCHAR(32)     NOT NULL,
    description     TEXT,
    CONSTRAINT ck_cap_category CHECK (category IN ('MODALITY', 'FEATURE'))
);

COMMENT ON TABLE llm_capability IS '能力字典：CHAT/EMBEDDING/ASR/VISION/TOOL/JSON_MODE/STREAM 等';

-- 2.3 模型：可插拔的能力单元
CREATE TABLE llm_model (
    id                  BIGSERIAL       PRIMARY KEY,
    provider_id         BIGINT          NOT NULL REFERENCES llm_provider(id) ON DELETE CASCADE,
    model_key           VARCHAR(160)    NOT NULL,
    display_name        VARCHAR(160),
    scope               VARCHAR(16)     NOT NULL,
    context_length      INT,
    max_output_tokens   INT,
    dimension           INT,
    discoverable        BOOLEAN         NOT NULL DEFAULT TRUE,
    default_params      JSONB           NOT NULL DEFAULT '{}'::jsonb,
    enabled             BOOLEAN         NOT NULL DEFAULT TRUE,
    created_at          TIMESTAMPTZ     NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ     NOT NULL DEFAULT now(),
    CONSTRAINT ck_model_scope CHECK (scope IN ('CHAT', 'EMBED', 'ASR')),
    CONSTRAINT uq_model_provider_key UNIQUE (provider_id, model_key)
);

COMMENT ON TABLE llm_model IS '模型。discoverable=true 表示可从 /models 拉到，false 表示需手填';
COMMENT ON COLUMN llm_model.dimension IS '仅 EMBED 模型使用，必须与向量列维度一致';

CREATE TABLE llm_model_capability (
    model_id        BIGINT  NOT NULL REFERENCES llm_model(id) ON DELETE CASCADE,
    capability_id   BIGINT  NOT NULL REFERENCES llm_capability(id) ON DELETE CASCADE,
    PRIMARY KEY (model_id, capability_id)
);

-- 2.4 参数元数据：让「自定义请求参数」有据可依，前端可据此渲染表单
CREATE TABLE llm_param_def (
    id              BIGSERIAL       PRIMARY KEY,
    code            VARCHAR(64)     NOT NULL UNIQUE,
    name            VARCHAR(128)    NOT NULL,
    value_type      VARCHAR(16)     NOT NULL,
    default_value   TEXT,
    min_value       NUMERIC,
    max_value       NUMERIC,
    applies_to      VARCHAR(16)     NOT NULL DEFAULT 'ALL',
    description     TEXT,
    enabled         BOOLEAN         NOT NULL DEFAULT TRUE,
    CONSTRAINT ck_param_type CHECK (
        value_type IN ('STRING', 'NUMBER', 'INTEGER', 'BOOLEAN', 'JSON')
    ),
    CONSTRAINT ck_param_scope CHECK (applies_to IN ('CHAT', 'EMBED', 'ASR', 'ALL'))
);

COMMENT ON TABLE llm_param_def IS '参数定义：temperature / top_p / response_format 等，前端据此渲染控件';

-- 2.5 用户端点：Provider 的实例（一次配置 = 一个 endpoint）
CREATE TABLE llm_endpoint (
    id                  BIGSERIAL       PRIMARY KEY,
    user_id             BIGINT          NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    provider_id         BIGINT          NOT NULL REFERENCES llm_provider(id),
    name                VARCHAR(128)    NOT NULL,
    scope               VARCHAR(16)     NOT NULL,
    base_url            VARCHAR(512)    NOT NULL,
    api_key_cipher      BYTEA           NOT NULL,
    api_key_iv          BYTEA           NOT NULL,
    api_key_tag         BYTEA           NOT NULL,
    api_key_mask        VARCHAR(32)     NOT NULL,
    timeout_ms          INT             NOT NULL DEFAULT 60000,
    max_retries         INT             NOT NULL DEFAULT 1,
    params              JSONB           NOT NULL DEFAULT '{}'::jsonb,
    status              VARCHAR(16)     NOT NULL DEFAULT 'ACTIVE',
    last_checked_at     TIMESTAMPTZ,
    last_latency_ms     INT,
    is_default          BOOLEAN         NOT NULL DEFAULT FALSE,
    created_at          TIMESTAMPTZ     NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ     NOT NULL DEFAULT now(),
    CONSTRAINT ck_endpoint_scope CHECK (scope IN ('CHAT', 'EMBED', 'ASR')),
    CONSTRAINT ck_endpoint_status CHECK (status IN ('ACTIVE', 'INVALID', 'DISABLED'))
);

COMMENT ON TABLE llm_endpoint IS '用户配置的接入点。Key 以 AES-256-GCM 密文分段存储，永不落明文';
COMMENT ON COLUMN llm_endpoint.params IS '端点级默认参数，优先级高于 model.default_params';

CREATE INDEX idx_endpoint_user ON llm_endpoint (user_id, scope) WHERE status <> 'DISABLED';

-- 2.6 端点下可选模型（同一模型在不同端点可配不同参数）
CREATE TABLE llm_endpoint_model (
    id              BIGSERIAL       PRIMARY KEY,
    endpoint_id     BIGINT          NOT NULL REFERENCES llm_endpoint(id) ON DELETE CASCADE,
    model_id        BIGINT          REFERENCES llm_model(id) ON DELETE SET NULL,
    model_key       VARCHAR(160)    NOT NULL,
    is_default      BOOLEAN         NOT NULL DEFAULT FALSE,
    params          JSONB           NOT NULL DEFAULT '{}'::jsonb,
    enabled         BOOLEAN         NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT now(),
    CONSTRAINT uq_endpoint_model UNIQUE (endpoint_id, model_key)
);

COMMENT ON COLUMN llm_endpoint_model.model_id IS '可为 NULL：用户手填的模型不在 llm_model 里';
COMMENT ON COLUMN llm_endpoint_model.params IS '最高优先级参数，覆盖 endpoint 与 model';

-- 2.7 参数预设：一组可复用的参数组合
CREATE TABLE llm_preset (
    id              BIGSERIAL       PRIMARY KEY,
    user_id         BIGINT          REFERENCES app_user(id) ON DELETE CASCADE,
    code            VARCHAR(64)     NOT NULL,
    name            VARCHAR(128)    NOT NULL,
    scope           VARCHAR(16)     NOT NULL DEFAULT 'ALL',
    description     TEXT,
    is_system       BOOLEAN         NOT NULL DEFAULT FALSE,
    enabled         BOOLEAN         NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT now(),
    CONSTRAINT ck_preset_scope CHECK (scope IN ('CHAT', 'EMBED', 'ASR', 'ALL'))
);

-- 系统预设（user_id IS NULL）与用户预设各用一条部分唯一索引。
-- 不能用 UNIQUE (user_id, code)：PostgreSQL 里 NULL 彼此不相等，
-- 系统预设会被反复插入而不是触发冲突。
CREATE UNIQUE INDEX uq_preset_system ON llm_preset (code) WHERE user_id IS NULL;
CREATE UNIQUE INDEX uq_preset_owner ON llm_preset (user_id, code) WHERE user_id IS NOT NULL;

COMMENT ON COLUMN llm_preset.user_id IS 'NULL 表示系统内置预设，所有用户可见';

CREATE TABLE llm_preset_item (
    id              BIGSERIAL       PRIMARY KEY,
    preset_id       BIGINT          NOT NULL REFERENCES llm_preset(id) ON DELETE CASCADE,
    param_code      VARCHAR(64)     NOT NULL,
    value_text      TEXT            NOT NULL,
    CONSTRAINT uq_preset_item UNIQUE (preset_id, param_code)
);

-- 2.8 调用日志：审计用，绝不记录提示词原文与 Key
CREATE TABLE llm_call_log (
    id              BIGSERIAL       PRIMARY KEY,
    user_id         BIGINT          REFERENCES app_user(id) ON DELETE SET NULL,
    endpoint_id     BIGINT          REFERENCES llm_endpoint(id) ON DELETE SET NULL,
    model_key       VARCHAR(160),
    operation       VARCHAR(32)     NOT NULL,
    status          VARCHAR(16)     NOT NULL,
    http_status     INT,
    latency_ms      INT,
    token_in        INT,
    token_out       INT,
    cost_estimate   NUMERIC(12,6),
    error_code      VARCHAR(64),
    trace_id        VARCHAR(64),
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT now(),
    CONSTRAINT ck_call_op CHECK (operation IN ('CHAT', 'EMBED', 'ASR', 'LIST_MODELS', 'TEST')),
    CONSTRAINT ck_call_status CHECK (status IN ('OK', 'ERROR', 'TIMEOUT'))
);

CREATE INDEX idx_call_log_user_time ON llm_call_log (user_id, created_at DESC);

COMMENT ON TABLE llm_call_log IS '模型调用审计。只记元数据，不记请求体与响应体';
-- =============================================================================
-- 三、知识域
-- =============================================================================

CREATE TABLE course (
    id              BIGSERIAL       PRIMARY KEY,
    user_id         BIGINT          NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    name            VARCHAR(128)    NOT NULL,
    color           VARCHAR(16),
    doc_count       INT             NOT NULL DEFAULT 0,
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT now(),
    CONSTRAINT uq_course_user_name UNIQUE (user_id, name)
);

CREATE TABLE document (
    id              BIGSERIAL       PRIMARY KEY,
    user_id         BIGINT          NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    course_id       BIGINT          REFERENCES course(id) ON DELETE SET NULL,
    title           VARCHAR(255)    NOT NULL,
    doc_type        VARCHAR(16)     NOT NULL,
    status          VARCHAR(16)     NOT NULL DEFAULT 'UPLOADING',
    progress        SMALLINT        NOT NULL DEFAULT 0,
    page_count      INT,
    duration_sec    INT,
    size_bytes      BIGINT,
    storage_key     VARCHAR(512),
    content_hash    VARCHAR(64),
    chunk_count     INT             NOT NULL DEFAULT 0,
    error_message   TEXT,
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ     NOT NULL DEFAULT now(),
    CONSTRAINT ck_doc_type CHECK (doc_type IN ('PDF', 'PPTX', 'DOCX', 'MARKDOWN', 'IMAGE', 'AUDIO')),
    CONSTRAINT ck_doc_status CHECK (status IN ('UPLOADING', 'PARSING', 'EMBEDDING', 'READY', 'FAILED')),
    CONSTRAINT ck_doc_progress CHECK (progress BETWEEN 0 AND 100)
);

CREATE INDEX idx_doc_user_status ON document (user_id, status);
CREATE INDEX idx_doc_title_trgm ON document USING gin (title gin_trgm_ops);

COMMENT ON COLUMN document.storage_key IS 'MinIO / 本地存储的对象键，不是完整 URL';

-- 页码级元数据：用于阅读器分页与 PDF 渲染比例
CREATE TABLE document_page (
    id              BIGSERIAL       PRIMARY KEY,
    document_id     BIGINT          NOT NULL REFERENCES document(id) ON DELETE CASCADE,
    page_no         INT             NOT NULL,
    title           VARCHAR(255),
    width_pt        NUMERIC(10,2),
    height_pt       NUMERIC(10,2),
    image_key       VARCHAR(512),
    CONSTRAINT uq_page UNIQUE (document_id, page_no)
);

-- 知识块：阅读器的证据锚点就落在这张表
CREATE TABLE document_chunk (
    id              BIGSERIAL       PRIMARY KEY,
    document_id     BIGINT          NOT NULL REFERENCES document(id) ON DELETE CASCADE,
    page_id         BIGINT          REFERENCES document_page(id) ON DELETE CASCADE,
    seq             INT             NOT NULL,
    content         TEXT            NOT NULL,
    page_no         INT,
    bbox            NUMERIC(6,4)[],
    audio_start_ms  INT,
    audio_end_ms    INT,
    token_count     INT,
    review_state    VARCHAR(16)     NOT NULL DEFAULT 'PENDING',
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT now(),
    CONSTRAINT ck_chunk_review CHECK (review_state IN ('PENDING', 'APPROVED', 'REJECTED'))
);

CREATE INDEX idx_chunk_doc_seq ON document_chunk (document_id, seq);
CREATE INDEX idx_chunk_content_trgm ON document_chunk USING gin (content gin_trgm_ops);

COMMENT ON COLUMN document_chunk.bbox IS '归一化矩形 [x,y,w,h]，范围 0~1，与页面尺寸无关，缩放安全';
COMMENT ON COLUMN document_chunk.audio_start_ms IS '音频类文档的锚点，单位毫秒';

-- 向量：按模型隔离，切换嵌入模型时不会串味
CREATE TABLE document_embedding (
    id              BIGSERIAL       PRIMARY KEY,
    chunk_id        BIGINT          NOT NULL REFERENCES document_chunk(id) ON DELETE CASCADE,
    endpoint_id     BIGINT          REFERENCES llm_endpoint(id) ON DELETE SET NULL,
    model_key       VARCHAR(160)    NOT NULL,
    dim             INT             NOT NULL,
    embedding       vector(1536)    NOT NULL,
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT now()
);

CREATE INDEX idx_embedding_hnsw ON document_embedding USING hnsw (embedding vector_cosine_ops);
CREATE INDEX idx_embedding_model ON document_embedding (model_key, dim);

COMMENT ON TABLE document_embedding IS
'向量。维度固定 1536：需要别的维度时按维度建同级表或用支持自定义维度的嵌入模型，
pgvector 的 vector(n) 不支持同一列存不同维度';

-- 解析任务
CREATE TABLE ingest_task (
    id              BIGSERIAL       PRIMARY KEY,
    user_id         BIGINT          NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    document_id     BIGINT          REFERENCES document(id) ON DELETE CASCADE,
    task_type       VARCHAR(32)     NOT NULL,
    status          VARCHAR(16)     NOT NULL DEFAULT 'PENDING',
    progress        SMALLINT        NOT NULL DEFAULT 0,
    message         VARCHAR(255),
    started_at      TIMESTAMPTZ,
    finished_at     TIMESTAMPTZ,
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT now(),
    CONSTRAINT ck_task_type CHECK (task_type IN ('PARSE', 'EMBED', 'OCR', 'ASR')),
    CONSTRAINT ck_task_status CHECK (status IN ('PENDING', 'RUNNING', 'DONE', 'FAILED', 'CANCELLED'))
);

CREATE INDEX idx_task_running ON ingest_task (user_id, status) WHERE status IN ('PENDING', 'RUNNING');

-- =============================================================================
-- 四、对话域
-- =============================================================================

CREATE TABLE conversation (
    id                  BIGSERIAL       PRIMARY KEY,
    user_id             BIGINT          NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    title               VARCHAR(255)    NOT NULL,
    source_document_id  BIGINT          REFERENCES document(id) ON DELETE SET NULL,
    message_count       INT             NOT NULL DEFAULT 0,
    created_at          TIMESTAMPTZ     NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ     NOT NULL DEFAULT now()
);

CREATE INDEX idx_conv_user_time ON conversation (user_id, updated_at DESC);

CREATE TABLE message (
    id              BIGSERIAL       PRIMARY KEY,
    conversation_id BIGINT          NOT NULL REFERENCES conversation(id) ON DELETE CASCADE,
    role            VARCHAR(16)     NOT NULL,
    content         TEXT            NOT NULL,
    help_level      VARCHAR(4),
    help_reason     VARCHAR(255),
    endpoint_id     BIGINT          REFERENCES llm_endpoint(id) ON DELETE SET NULL,
    model_key       VARCHAR(160),
    token_in        INT,
    token_out       INT,
    cost_estimate   NUMERIC(12,6),
    latency_ms      INT,
    trace_id        VARCHAR(64),
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT now(),
    CONSTRAINT ck_msg_role CHECK (role IN ('USER', 'ASSISTANT', 'SYSTEM')),
    CONSTRAINT ck_msg_level CHECK (help_level IS NULL OR help_level IN ('L1', 'L2', 'L3'))
);

CREATE INDEX idx_msg_conv_time ON message (conversation_id, created_at);

COMMENT ON COLUMN message.help_level IS '本次回答的帮助强度，L2 的回答会挂用户反馈按钮';

CREATE TABLE message_citation (
    id              BIGSERIAL       PRIMARY KEY,
    message_id      BIGINT          NOT NULL REFERENCES message(id) ON DELETE CASCADE,
    chunk_id        BIGINT          NOT NULL REFERENCES document_chunk(id) ON DELETE CASCADE,
    seq             INT             NOT NULL,
    anchor_text     VARCHAR(32),
    CONSTRAINT uq_citation UNIQUE (message_id, chunk_id)
);

COMMENT ON COLUMN message_citation.anchor_text IS '展示用锚点：p.37 或 12:35，点击可跳阅读器';
-- =============================================================================
-- 五、学习域
-- =============================================================================

CREATE TABLE review_item (
    id                  BIGSERIAL       PRIMARY KEY,
    user_id             BIGINT          NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    document_id         BIGINT          REFERENCES document(id) ON DELETE SET NULL,
    chunk_id            BIGINT          REFERENCES document_chunk(id) ON DELETE SET NULL,
    subject             VARCHAR(64),
    name                VARCHAR(255)    NOT NULL,
    mastery             SMALLINT        NOT NULL DEFAULT 0,
    review_count        INT             NOT NULL DEFAULT 0,
    due_at              TIMESTAMPTZ,
    last_reviewed_at    TIMESTAMPTZ,
    created_at          TIMESTAMPTZ     NOT NULL DEFAULT now(),
    CONSTRAINT ck_review_mastery CHECK (mastery BETWEEN 0 AND 100)
);

CREATE INDEX idx_review_due ON review_item (user_id, due_at) WHERE due_at IS NOT NULL;

COMMENT ON COLUMN review_item.mastery IS '掌握度 0-100，复习页按它升序排薄弱项';

CREATE TABLE review_question (
    id              BIGSERIAL       PRIMARY KEY,
    review_item_id  BIGINT          NOT NULL REFERENCES review_item(id) ON DELETE CASCADE,
    stem            TEXT            NOT NULL,
    correct_key     VARCHAR(4),
    explanation     TEXT,
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT now()
);

CREATE TABLE review_option (
    id              BIGSERIAL       PRIMARY KEY,
    question_id     BIGINT          NOT NULL REFERENCES review_question(id) ON DELETE CASCADE,
    option_key      VARCHAR(4)      NOT NULL,
    content         TEXT            NOT NULL,
    seq             INT             NOT NULL,
    CONSTRAINT uq_option UNIQUE (question_id, option_key)
);

CREATE TABLE review_session (
    id              BIGSERIAL       PRIMARY KEY,
    user_id         BIGINT          NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    total           INT             NOT NULL DEFAULT 0,
    answered        INT             NOT NULL DEFAULT 0,
    correct_count   INT             NOT NULL DEFAULT 0,
    started_at      TIMESTAMPTZ     NOT NULL DEFAULT now(),
    finished_at     TIMESTAMPTZ
);

CREATE TABLE review_answer (
    id              BIGSERIAL       PRIMARY KEY,
    session_id      BIGINT          NOT NULL REFERENCES review_session(id) ON DELETE CASCADE,
    question_id     BIGINT          NOT NULL REFERENCES review_question(id) ON DELETE CASCADE,
    chosen_key      VARCHAR(4),
    correct         BOOLEAN         NOT NULL,
    skipped         BOOLEAN         NOT NULL DEFAULT FALSE,
    used_hint       BOOLEAN         NOT NULL DEFAULT FALSE,
    answered_at     TIMESTAMPTZ     NOT NULL DEFAULT now()
);

CREATE INDEX idx_answer_session ON review_answer (session_id);

-- 干预事件：全系统最有价值的一张表，把「节制」变成可统计的数据
CREATE TABLE help_event (
    id                      BIGSERIAL       PRIMARY KEY,
    user_id                 BIGINT          NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    message_id              BIGINT          REFERENCES message(id) ON DELETE SET NULL,
    review_item_id          BIGINT          REFERENCES review_item(id) ON DELETE SET NULL,
    level                   VARCHAR(4)      NOT NULL,
    rule_hit                VARCHAR(64),
    model_score             NUMERIC(4,3),
    reason                  VARCHAR(255),
    helpful                 BOOLEAN,
    resolved_independently  BOOLEAN,
    created_at              TIMESTAMPTZ     NOT NULL DEFAULT now(),
    CONSTRAINT ck_help_level CHECK (level IN ('L1', 'L2', 'L3'))
);

CREATE INDEX idx_help_user_time ON help_event (user_id, created_at DESC);

COMMENT ON TABLE help_event IS
'干预判定记录。helpful 来自用户反馈，resolved_independently 来自后续自测，
两者合起来才能算出「用了帮助后是否独立做对」这条学习曲线';

CREATE TABLE todo_item (
    id              BIGSERIAL       PRIMARY KEY,
    user_id         BIGINT          NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    title           VARCHAR(255)    NOT NULL,
    done            BOOLEAN         NOT NULL DEFAULT FALSE,
    source          VARCHAR(255),
    due_at          TIMESTAMPTZ,
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ     NOT NULL DEFAULT now()
);

CREATE INDEX idx_todo_user ON todo_item (user_id, done);

-- =============================================================================
-- 六、系统域
-- =============================================================================

CREATE TABLE user_feedback (
    id              BIGSERIAL       PRIMARY KEY,
    user_id         BIGINT          REFERENCES app_user(id) ON DELETE SET NULL,
    feedback_type   VARCHAR(16)     NOT NULL,
    content         TEXT            NOT NULL,
    contact         VARCHAR(160),
    status          VARCHAR(16)     NOT NULL DEFAULT 'OPEN',
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT now(),
    CONSTRAINT ck_fb_type CHECK (feedback_type IN ('BUG', 'SUGGESTION', 'OTHER')),
    CONSTRAINT ck_fb_status CHECK (status IN ('OPEN', 'IN_PROGRESS', 'CLOSED'))
);

CREATE TABLE audit_log (
    id              BIGSERIAL       PRIMARY KEY,
    user_id         BIGINT          REFERENCES app_user(id) ON DELETE SET NULL,
    action          VARCHAR(64)     NOT NULL,
    target_type     VARCHAR(32),
    target_id       BIGINT,
    detail          JSONB           NOT NULL DEFAULT '{}'::jsonb,
    ip              VARCHAR(64),
    trace_id        VARCHAR(64),
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT now()
);

CREATE INDEX idx_audit_user_time ON audit_log (user_id, created_at DESC);

COMMENT ON TABLE audit_log IS '审计日志。detail 中禁止写入 API Key、提示词原文等敏感内容';

CREATE TABLE app_config (
    key             VARCHAR(128)    PRIMARY KEY,
    value           JSONB           NOT NULL,
    description     VARCHAR(255),
    updated_at      TIMESTAMPTZ     NOT NULL DEFAULT now()
);

COMMENT ON TABLE app_config IS '系统级键值配置，如默认帮助强度、上传大小上限';
-- =============================================================================
-- 七、种子数据：能力、厂商、模型、参数、预设
-- 全部 ON CONFLICT DO NOTHING，可重复执行
-- =============================================================================

-- 7.1 能力字典
INSERT INTO llm_capability (code, name, category, description) VALUES
    ('CHAT',      '对话',      'MODALITY', '文本对话与推理'),
    ('EMBEDDING', '向量化',    'MODALITY', '把文本转成向量'),
    ('ASR',       '语音识别',  'MODALITY', '把音频转成文字'),
    ('VISION',    '图像理解',  'MODALITY', '可读取图片内容'),
    ('STREAM',    '流式输出',  'FEATURE',  '支持 SSE 增量返回'),
    ('JSON_MODE', 'JSON 模式', 'FEATURE',  '可强制结构化输出'),
    ('TOOL',      '工具调用',  'FEATURE',  '支持 function calling')
ON CONFLICT (code) DO NOTHING;

-- 7.2 厂商（新增厂商只需在此追加一行）
INSERT INTO llm_provider (code, name, protocol, default_base_url, auth_style, models_path, chat_path, embed_path, doc_url, icon, sort_order) VALUES
    ('deepseek',    'DeepSeek',   'OPENAI_COMPAT', 'https://api.deepseek.com/v1',                      'BEARER', '/models', '/chat/completions', '/embeddings', 'https://platform.deepseek.com',            'ds',  10),
    ('openai',      'OpenAI',     'OPENAI_COMPAT', 'https://api.openai.com/v1',                        'BEARER', '/models', '/chat/completions', '/embeddings', 'https://platform.openai.com/docs',         'oa',  20),
    ('dashscope',   '阿里通义',   'OPENAI_COMPAT', 'https://dashscope.aliyuncs.com/compatible-mode/v1','BEARER', '/models', '/chat/completions', '/embeddings', 'https://help.aliyun.com/zh/model-studio',   'qw',  30),
    ('zhipu',       '智谱 GLM',   'OPENAI_COMPAT', 'https://open.bigmodel.cn/api/paas/v4',             'BEARER', '/models', '/chat/completions', '/embeddings', 'https://open.bigmodel.cn/dev/api',         'glm', 40),
    ('moonshot',    'Moonshot',   'OPENAI_COMPAT', 'https://api.moonshot.cn/v1',                       'BEARER', '/models', '/chat/completions', '/embeddings', 'https://platform.moonshot.cn/docs',        'ms',  50),
    ('siliconflow', '硅基流动',   'OPENAI_COMPAT', 'https://api.siliconflow.cn/v1',                    'BEARER', '/models', '/chat/completions', '/embeddings', 'https://docs.siliconflow.cn',              'sf',  60),
    ('ollama',      '本地 Ollama','OLLAMA',        'http://localhost:11434/v1',                        'NONE',   '/models', '/chat/completions', '/embeddings', 'https://github.com/ollama/ollama',         'ol',  70),
    ('custom',      '自定义',     'CUSTOM',        NULL,                                               'BEARER', '/models', '/chat/completions', '/embeddings', NULL,                                       'cu',  99)
ON CONFLICT (code) DO NOTHING;

-- 7.3 模型（按厂商插入，能力关联随后补）
INSERT INTO llm_model (provider_id, model_key, display_name, scope, context_length, max_output_tokens, dimension, discoverable)
SELECT p.id, v.model_key, v.display_name, v.scope, v.ctx, v.max_out, v.dim, TRUE
FROM llm_provider p
JOIN (VALUES
    ('deepseek',    'deepseek-chat',              'DeepSeek Chat',     'CHAT',  65536, 8192, NULL),
    ('deepseek',    'deepseek-reasoner',          'DeepSeek R1',       'CHAT',  65536, 8192, NULL),
    ('openai',      'gpt-4o-mini',                'GPT-4o mini',       'CHAT', 128000, 16384, NULL),
    ('openai',      'gpt-4o',                     'GPT-4o',            'CHAT', 128000, 16384, NULL),
    ('openai',      'text-embedding-3-small',     'Embedding 3 Small', 'EMBED', NULL,  NULL, 1536),
    ('openai',      'text-embedding-3-large',     'Embedding 3 Large', 'EMBED', NULL,  NULL, 3072),
    ('dashscope',   'qwen-plus',                  '通义千问 Plus',     'CHAT',  131072, 8192, NULL),
    ('dashscope',   'qwen-max',                   '通义千问 Max',      'CHAT',  32768,  8192, NULL),
    ('dashscope',   'text-embedding-v3',          '通义向量 v3',       'EMBED', NULL,  NULL, 1024),
    ('zhipu',       'glm-4-plus',                 'GLM-4 Plus',        'CHAT',  128000, 4096, NULL),
    ('zhipu',       'glm-4-flash',                'GLM-4 Flash',       'CHAT',  128000, 4096, NULL),
    ('zhipu',       'embedding-3',                'GLM 向量 3',        'EMBED', NULL,  NULL, 2048),
    ('moonshot',    'moonshot-v1-8k',             'Moonshot 8K',       'CHAT',    8192, 4096, NULL),
    ('moonshot',    'moonshot-v1-32k',            'Moonshot 32K',      'CHAT',   32768, 4096, NULL),
    ('siliconflow', 'Qwen/Qwen2.5-7B-Instruct',   'Qwen2.5 7B',        'CHAT',   32768, 4096, NULL),
    ('siliconflow', 'BAAI/bge-m3',                'BGE-M3',            'EMBED', NULL,  NULL, 1024),
    ('ollama',      'qwen2.5:7b',                 'Qwen2.5 7B 本地',   'CHAT',   32768, 4096, NULL),
    ('ollama',      'bge-m3',                     'BGE-M3 本地',       'EMBED', NULL,  NULL, 1024)
) AS v(provider_code, model_key, display_name, scope, ctx, max_out, dim) ON p.code = v.provider_code
ON CONFLICT (provider_id, model_key) DO NOTHING;

-- 7.4 模型能力关联
INSERT INTO llm_model_capability (model_id, capability_id)
SELECT m.id, c.id
FROM llm_model m
JOIN (VALUES
    ('deepseek-chat',            'CHAT'),
    ('deepseek-chat',            'STREAM'),
    ('deepseek-chat',            'JSON_MODE'),
    ('deepseek-reasoner',        'CHAT'),
    ('deepseek-reasoner',        'STREAM'),
    ('gpt-4o-mini',              'CHAT'),
    ('gpt-4o-mini',              'STREAM'),
    ('gpt-4o-mini',              'JSON_MODE'),
    ('gpt-4o-mini',              'TOOL'),
    ('gpt-4o-mini',              'VISION'),
    ('gpt-4o',                   'CHAT'),
    ('gpt-4o',                   'STREAM'),
    ('gpt-4o',                   'JSON_MODE'),
    ('gpt-4o',                   'TOOL'),
    ('gpt-4o',                   'VISION'),
    ('text-embedding-3-small',   'EMBEDDING'),
    ('text-embedding-3-large',   'EMBEDDING'),
    ('qwen-plus',                'CHAT'),
    ('qwen-plus',                'STREAM'),
    ('qwen-plus',                'JSON_MODE'),
    ('qwen-max',                 'CHAT'),
    ('qwen-max',                 'STREAM'),
    ('text-embedding-v3',        'EMBEDDING'),
    ('glm-4-plus',               'CHAT'),
    ('glm-4-plus',               'STREAM'),
    ('glm-4-plus',               'JSON_MODE'),
    ('glm-4-flash',              'CHAT'),
    ('glm-4-flash',              'STREAM'),
    ('embedding-3',              'EMBEDDING'),
    ('moonshot-v1-8k',           'CHAT'),
    ('moonshot-v1-8k',           'STREAM'),
    ('moonshot-v1-32k',          'CHAT'),
    ('moonshot-v1-32k',          'STREAM'),
    ('Qwen/Qwen2.5-7B-Instruct', 'CHAT'),
    ('Qwen/Qwen2.5-7B-Instruct', 'STREAM'),
    ('BAAI/bge-m3',              'EMBEDDING'),
    ('qwen2.5:7b',               'CHAT'),
    ('qwen2.5:7b',               'STREAM'),
    ('bge-m3',                   'EMBEDDING')
) AS v(model_key, cap_code) ON m.model_key = v.model_key
JOIN llm_capability c ON c.code = v.cap_code
ON CONFLICT DO NOTHING;

-- 7.5 参数定义（前端「自定义请求参数」据此渲染类型与校验）
INSERT INTO llm_param_def (code, name, value_type, default_value, min_value, max_value, applies_to, description) VALUES
    ('temperature',        '随机性',        'NUMBER',  '0.7',   0,     2,   'CHAT', '越大越发散，越小越确定'),
    ('top_p',              '核采样',        'NUMBER',  '1',     0,     1,   'CHAT', '与 temperature 二选一调整'),
    ('max_tokens',         '最大输出长度',  'INTEGER', '2048',  1, 32768,   'CHAT', '单次回答的 token 上限'),
    ('frequency_penalty',  '频率惩罚',      'NUMBER',  '0',    -2,     2,   'CHAT', '降低重复用词'),
    ('presence_penalty',   '存在惩罚',      'NUMBER',  '0',    -2,     2,   'CHAT', '鼓励引入新话题'),
    ('seed',               '随机种子',      'INTEGER', NULL,    0, 4294967295, 'CHAT', '固定后输出可复现'),
    ('stop',               '停止词',        'JSON',    NULL, NULL, NULL,   'CHAT', '命中即停止生成，字符串数组'),
    ('response_format',    '输出格式',      'JSON',    NULL, NULL, NULL,   'CHAT', '如 {"type":"json_object"}'),
    ('dimensions',         '向量维度',      'INTEGER', NULL,  256,  3072,  'EMBED', '部分嵌入模型支持自定义维度'),
    ('language',           '识别语种',      'STRING',  'zh',   NULL, NULL,  'ASR',  '语音识别语种，如 zh / en')
ON CONFLICT (code) DO NOTHING;

-- 7.6 系统预设（user_id 为 NULL，所有用户可见）
INSERT INTO llm_preset (user_id, code, name, scope, description, is_system) VALUES
    (NULL, 'balanced',  '平衡',      'CHAT', '默认推荐，兼顾稳定与表达', TRUE),
    (NULL, 'precise',   '精确',      'CHAT', '答疑与代码场景，输出更确定', TRUE),
    (NULL, 'creative',  '发散',      'CHAT', '头脑风暴与写作场景',       TRUE),
    (NULL, 'cheap',     '省钱',      'CHAT', '限制输出长度，降低消耗',   TRUE)
ON CONFLICT DO NOTHING;

INSERT INTO llm_preset_item (preset_id, param_code, value_text)
SELECT p.id, v.param_code, v.value_text
FROM llm_preset p
JOIN (VALUES
    ('balanced', 'temperature', '0.7'),
    ('balanced', 'top_p',       '1'),
    ('precise',  'temperature', '0.2'),
    ('precise',  'top_p',       '0.9'),
    ('creative', 'temperature', '1.1'),
    ('creative', 'top_p',       '0.95'),
    ('cheap',    'max_tokens',  '800')
) AS v(preset_code, param_code, value_text) ON p.code = v.preset_code AND p.is_system = TRUE
ON CONFLICT DO NOTHING;

-- 7.7 系统配置
INSERT INTO app_config (key, value, description) VALUES
    ('help.default_level',      '"L2"',  '新用户默认帮助强度'),
    ('upload.max_size_mb',      '100',   '单文件上传上限'),
    ('vector.default_dim',      '1536',  '首版固定向量维度'),
    ('chat.max_context_tokens', '8192',  '拼进提示词的上下文预算')
ON CONFLICT (key) DO NOTHING;
