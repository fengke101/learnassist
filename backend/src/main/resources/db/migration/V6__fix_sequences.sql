-- =============================================================================
-- 修正自增序列
--
-- 开发过程中手工 INSERT 过带显式 id 的测试数据（document / document_chunk 等），
-- 这些行不会推进 BIGSERIAL 的序列，之后程序插入就撞主键。
-- 这里把所有带 id 序列的表的序列对齐到当前最大值。
--
-- 幂等：可以重复执行。
-- =============================================================================

DO $$
DECLARE
    t text;
    seq text;
    max_id bigint;
BEGIN
    FOR t IN
        SELECT tablename FROM pg_tables
        WHERE schemaname = 'public'
          AND tablename <> 'flyway_schema_history'
        ORDER BY tablename
    LOOP
        -- app_config 这类表主键不是 id，必须跳过，
        -- 否则 pg_get_serial_sequence 会直接抛 "column id does not exist"
        IF NOT EXISTS (
            SELECT 1 FROM information_schema.columns
            WHERE table_schema = 'public' AND table_name = t AND column_name = 'id'
        ) THEN
            CONTINUE;
        END IF;

        seq := pg_get_serial_sequence('public.' || t, 'id');
        IF seq IS NULL THEN
            CONTINUE;
        END IF;

        EXECUTE format('SELECT COALESCE(MAX(id), 0) FROM public.%I', t) INTO max_id;
        IF max_id > 0 THEN
            PERFORM setval(seq, max_id);
        END IF;
    END LOOP;
END $$;
