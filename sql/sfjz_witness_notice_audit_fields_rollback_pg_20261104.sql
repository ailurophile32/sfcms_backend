-- 仅结构回滚，不恢复已舍弃的台账旧值；删除通知新列会丢失实施后的审核字段值。
-- 应与旧应用代码配套执行，禁止自动回滚。仅在明确需要回退时使用。
BEGIN;
SET LOCAL lock_timeout = '10s';
ALTER TABLE sf_internal_witness_plan ADD COLUMN IF NOT EXISTS witness_result SMALLINT DEFAULT NULL;
ALTER TABLE sf_internal_witness_plan ADD COLUMN IF NOT EXISTS is_over_point SMALLINT NOT NULL DEFAULT 0;
COMMENT ON COLUMN sf_internal_witness_plan.witness_result IS '见证状态：1一次通过、2非一次通过；结构回滚不恢复旧数据';
COMMENT ON COLUMN sf_internal_witness_plan.is_over_point IS '是否越点：0否、1是；结构回滚不恢复旧数据';
DROP INDEX IF EXISTS idx_wn_internal_latest_audit;
ALTER TABLE sf_witness_notice DROP CONSTRAINT IF EXISTS ck_wn_witness_status;
ALTER TABLE sf_witness_notice DROP CONSTRAINT IF EXISTS ck_wn_is_over_point;
ALTER TABLE sf_witness_notice DROP COLUMN IF EXISTS witness_status;
ALTER TABLE sf_witness_notice DROP COLUMN IF EXISTS is_over_point;
COMMIT;
