-- 厂内计划下达批次和本轮通知批次；在目标连接库执行，不迁移历史数据。
BEGIN;
ALTER TABLE sf_internal_witness_plan ADD COLUMN IF NOT EXISTS batch_id CHAR(36) DEFAULT NULL;
ALTER TABLE sf_witness_notice ADD COLUMN IF NOT EXISTS batch_id CHAR(36) DEFAULT NULL;
COMMENT ON COLUMN sf_internal_witness_plan.batch_id IS '厂内见证计划固定下达批次UUID，空值为非批量计划';
COMMENT ON COLUMN sf_witness_notice.batch_id IS '本轮见证通知固定批次UUID，空值为非批量通知';
CREATE INDEX IF NOT EXISTS idx_iwp_batch_active ON sf_internal_witness_plan(batch_id, del_flag);
CREATE INDEX IF NOT EXISTS idx_wn_batch_active ON sf_witness_notice(batch_id, del_flag);
CREATE UNIQUE INDEX IF NOT EXISTS uk_wn_batch_plan_active ON sf_witness_notice(batch_id, internal_plan_id, del_flag);
COMMIT;
-- 核验：两列均可空，默认NULL；历史数据维持NULL；批次成员不可拆分。
SELECT table_name, column_name, data_type, character_maximum_length, is_nullable, column_default
FROM information_schema.columns WHERE table_schema = 'public' AND column_name = 'batch_id'
AND table_name IN ('sf_internal_witness_plan', 'sf_witness_notice');
