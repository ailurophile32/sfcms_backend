-- 厂内台账审核字段迁至见证通知；在目标连接库执行，可重复执行。
-- 用户确认：台账旧值直接舍弃，不迁移、不补算历史，不清空其它业务数据。
BEGIN;
SET LOCAL lock_timeout = '10s';
ALTER TABLE sf_witness_notice ADD COLUMN IF NOT EXISTS witness_status SMALLINT DEFAULT NULL;
ALTER TABLE sf_witness_notice ADD COLUMN IF NOT EXISTS is_over_point SMALLINT NOT NULL DEFAULT 0;
COMMENT ON COLUMN sf_witness_notice.witness_status IS '厂内审核关闭见证状态：1一次通过、2非一次通过；执行结论仍为witness_result，审核前为空';
COMMENT ON COLUMN sf_witness_notice.is_over_point IS '厂内审核关闭是否越点：0否、1是；每张新通知默认否，可由审核办理人编辑';
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid = 'sf_witness_notice'::regclass AND conname = 'ck_wn_witness_status') THEN
        ALTER TABLE sf_witness_notice ADD CONSTRAINT ck_wn_witness_status CHECK (witness_status IN (1, 2));
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid = 'sf_witness_notice'::regclass AND conname = 'ck_wn_is_over_point') THEN
        ALTER TABLE sf_witness_notice ADD CONSTRAINT ck_wn_is_over_point CHECK (is_over_point IN (0, 1));
    END IF;
END $$;
-- 已核对现有索引缺少按来源计划及通知顺序取最新审核事实的组合索引。
CREATE INDEX IF NOT EXISTS idx_wn_internal_latest_audit
    ON sf_witness_notice (internal_plan_id, notice_id DESC)
    WHERE del_flag = '0' AND supplier_plan_id IS NULL;
ALTER TABLE sf_internal_witness_plan DROP COLUMN IF EXISTS witness_result;
ALTER TABLE sf_internal_witness_plan DROP COLUMN IF EXISTS is_over_point;
DELETE FROM sys_table_column_default
 WHERE table_name = 'plan-internal-witness-plan' AND column_key IN ('witnessResult', 'isOverPoint');
DELETE FROM sys_user_table_column_preference
 WHERE table_name = 'plan-internal-witness-plan' AND column_key IN ('witnessResult', 'isOverPoint');
COMMIT;
-- 核验：台账两列不存在，通知字段类型、默认值、注释与约束符合契约。
SELECT current_database() AS database_name, table_name, column_name, data_type, is_nullable, column_default
FROM information_schema.columns WHERE table_schema = 'public'
 AND table_name IN ('sf_internal_witness_plan', 'sf_witness_notice')
 AND column_name IN ('witness_result', 'witness_status', 'is_over_point') ORDER BY table_name, column_name;
SELECT conname, pg_get_constraintdef(oid) FROM pg_constraint
 WHERE conrelid = 'sf_witness_notice'::regclass AND conname IN ('ck_wn_witness_status', 'ck_wn_is_over_point');
SELECT indexdef FROM pg_indexes WHERE schemaname = 'public' AND indexname = 'idx_wn_internal_latest_audit';
