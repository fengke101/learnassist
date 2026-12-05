-- =============================================================================
-- 演示用户
--
-- 登录功能尚未接入，Controller 里暂时用固定 userId=1。
-- llm_endpoint.user_id 有外键约束，所以这个用户必须先存在。
-- 接入 Sa-Token 后本脚本可以保留（开发环境仍需要它做数据归属）。
-- =============================================================================

INSERT INTO app_user (id, username, email, password_hash, initials, status)
VALUES (
    1,
    'demo',
    'demo@learnassist.local',
    -- BCrypt("password")，登录功能上线后会替换成真实注册流程
    '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy',
    'D',
    'ACTIVE'
)
ON CONFLICT (id) DO NOTHING;

-- 显式推进自增序列，避免后续注册的用户撞上 id=1
SELECT setval(
    pg_get_serial_sequence('app_user', 'id'),
    GREATEST((SELECT MAX(id) FROM app_user), 1)
);
