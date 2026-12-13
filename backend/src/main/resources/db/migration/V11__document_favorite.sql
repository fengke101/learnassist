-- =============================================================================
-- 文档收藏
--
-- 只存「用户 ↔ 文档」的关系，不存标题等快照：收藏列表从 document 现取，
-- 文档改名 / 换状态后收藏列表跟着变，不会出现幽灵条目。
-- 用户或文档被删时收藏行由外键级联清理，不留孤儿。
-- =============================================================================

CREATE TABLE document_favorite (
    id              BIGSERIAL       PRIMARY KEY,
    user_id         BIGINT          NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    document_id     BIGINT          NOT NULL REFERENCES document(id) ON DELETE CASCADE,
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT now(),
    CONSTRAINT uq_favorite_user_doc UNIQUE (user_id, document_id)
);

-- 收藏列表的固定取法：按人取、按收藏时间倒序
CREATE INDEX idx_favorite_user_created ON document_favorite (user_id, created_at DESC);

COMMENT ON TABLE document_favorite IS '文档收藏。唯一约束挡住重复收藏，级联删除保证不留孤儿';
COMMENT ON COLUMN document_favorite.created_at IS '收藏时间，收藏列表按它倒序';
