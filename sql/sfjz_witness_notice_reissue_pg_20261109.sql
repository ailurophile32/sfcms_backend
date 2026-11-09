-- 不合格重发：历史数据各自保留为首版，不推断以前通知之间的关系。
BEGIN;
ALTER TABLE sf_witness_notice ADD COLUMN IF NOT EXISTS revision_root_id bigint;
ALTER TABLE sf_witness_notice ADD COLUMN IF NOT EXISTS previous_notice_id bigint;
ALTER TABLE sf_witness_notice ADD COLUMN IF NOT EXISTS revision_no integer NOT NULL DEFAULT 1;
UPDATE sf_witness_notice SET revision_root_id = notice_id WHERE revision_root_id IS NULL;
ALTER TABLE sf_witness_notice ALTER COLUMN revision_root_id SET NOT NULL;
COMMENT ON COLUMN sf_witness_notice.revision_root_id IS '重发版本链首张通知ID；首版为自身ID';
COMMENT ON COLUMN sf_witness_notice.previous_notice_id IS '上一版本通知ID，首版为空';
COMMENT ON COLUMN sf_witness_notice.revision_no IS '业务重发版本号，从1递增，与保存版本version独立';
CREATE OR REPLACE FUNCTION sf_witness_notice_init_revision() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    NEW.revision_root_id := coalesce(NEW.revision_root_id, NEW.notice_id);
    RETURN NEW;
END $$;
DROP TRIGGER IF EXISTS trg_wn_init_revision ON sf_witness_notice;
CREATE TRIGGER trg_wn_init_revision BEFORE INSERT ON sf_witness_notice
    FOR EACH ROW EXECUTE FUNCTION sf_witness_notice_init_revision();
CREATE UNIQUE INDEX IF NOT EXISTS uk_wn_revision ON sf_witness_notice (revision_root_id, revision_no);
CREATE INDEX IF NOT EXISTS idx_wn_current_revision ON sf_witness_notice (revision_root_id, revision_no DESC) WHERE del_flag = '0';
CREATE UNIQUE INDEX IF NOT EXISTS uk_wn_previous_active ON sf_witness_notice (previous_notice_id)
    WHERE previous_notice_id IS NOT NULL AND del_flag = '0';
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid = 'sf_witness_notice'::regclass AND conname = 'ck_wn_revision_no') THEN
        ALTER TABLE sf_witness_notice ADD CONSTRAINT ck_wn_revision_no CHECK (revision_no > 0);
    END IF;
END $$;
COMMENT ON COLUMN sf_witness_notice.status IS '状态：0草稿、1处理中、2已关闭、3已终止、4不合格结束';
COMMENT ON COLUMN sf_internal_witness_plan.plan_status IS '状态：0待下达、1旧确认、2待发通知单、3待执行、4执行中、5见证通知已完成、6旧取消、7手工关闭、8见证不合格请重发通知单';
COMMENT ON COLUMN sf_supplier_witness_plan.plan_status IS '状态：0旧待下达、1旧确认、2待发通知单、3待执行、4执行中、5执行完毕、6见证不合格请重发通知单';
COMMIT;
