-- 仅未产生批次业务数据时允许回滚。必须同时回滚前后端版本。
BEGIN;
DO $$ BEGIN
  IF EXISTS (SELECT 1 FROM sf_internal_witness_plan WHERE batch_id IS NOT NULL)
     OR EXISTS (SELECT 1 FROM sf_witness_notice WHERE batch_id IS NOT NULL) THEN
    RAISE EXCEPTION '已有批次业务数据，禁止删除批次字段回滚';
  END IF;
END $$;
DROP INDEX IF EXISTS uk_wn_batch_plan_active;
DROP INDEX IF EXISTS idx_wn_batch_active;
DROP INDEX IF EXISTS idx_iwp_batch_active;
ALTER TABLE sf_witness_notice DROP COLUMN batch_id;
ALTER TABLE sf_internal_witness_plan DROP COLUMN batch_id;
COMMIT;
