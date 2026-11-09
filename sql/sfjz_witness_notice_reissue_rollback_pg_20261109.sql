-- 已产生新状态或重发链时禁止破坏业务事实；先保留数据库快照并完成在途单据处理。
BEGIN;
DO $$ BEGIN
    IF EXISTS (SELECT 1 FROM sf_witness_notice WHERE previous_notice_id IS NOT NULL OR status = 4)
       OR EXISTS (SELECT 1 FROM sf_internal_witness_plan WHERE plan_status = 8)
       OR EXISTS (SELECT 1 FROM sf_supplier_witness_plan WHERE plan_status = 6) THEN
        RAISE EXCEPTION '已有不合格重发业务数据，不能直接移除版本链；请使用保留数据的应用回退方案';
    END IF;
END $$;
DROP TRIGGER IF EXISTS trg_wn_init_revision ON sf_witness_notice;
DROP FUNCTION IF EXISTS sf_witness_notice_init_revision();
DROP INDEX IF EXISTS uk_wn_revision;
DROP INDEX IF EXISTS idx_wn_current_revision;
DROP INDEX IF EXISTS uk_wn_previous_active;
ALTER TABLE sf_witness_notice DROP CONSTRAINT IF EXISTS ck_wn_revision_no;
ALTER TABLE sf_witness_notice DROP COLUMN IF EXISTS previous_notice_id,
    DROP COLUMN IF EXISTS revision_no, DROP COLUMN IF EXISTS revision_root_id;
COMMENT ON COLUMN sf_witness_notice.status IS '状态：0草稿、1处理中、2已关闭、3已终止';
COMMENT ON COLUMN sf_internal_witness_plan.plan_status IS '状态：0待下达、1旧确认、2待发通知单、3待执行、4执行中、5见证通知已完成、6旧取消、7手工关闭';
COMMENT ON COLUMN sf_supplier_witness_plan.plan_status IS '状态：0旧待下达、1旧确认、2待发通知单、3待执行、4执行中、5执行完毕';
COMMIT;
