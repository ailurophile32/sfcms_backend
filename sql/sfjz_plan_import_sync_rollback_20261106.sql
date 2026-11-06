-- 仅在停止新功能写入后人工执行；遇到业务冲突直接中止，禁止删除业务数据恢复约束。
BEGIN;
DO $$ BEGIN
 IF EXISTS (SELECT 1 FROM sf_component_plan GROUP BY plan_month,del_flag HAVING count(*)>1) THEN RAISE EXCEPTION '同月多份计划已存在，禁止恢复年月唯一约束'; END IF;
 IF EXISTS (SELECT 1 FROM sf_component_plan_detail GROUP BY plan_id,job_no,ref_drawing_no,component_name,process_name,start_date,del_flag HAVING count(*)>1) THEN RAISE EXCEPTION '不同工区明细与旧唯一键冲突，禁止回滚'; END IF;
 IF EXISTS (SELECT 1 FROM sf_supervision_agreement WHERE maintenance_status=0) THEN RAISE EXCEPTION '仍有待完善草稿，禁止删除维护状态'; END IF;
END $$;
DROP INDEX IF EXISTS idx_sf_component_plan_month;
CREATE UNIQUE INDEX uk_sf_component_plan_month ON sf_component_plan(plan_month,del_flag);
DROP INDEX uk_sf_cpd_unique;
CREATE UNIQUE INDEX uk_sf_cpd_unique ON sf_component_plan_detail(plan_id,job_no,ref_drawing_no,component_name,process_name,start_date,del_flag);
DROP INDEX IF EXISTS idx_sdp_import_latest;
DROP INDEX IF EXISTS idx_scp_import_latest;
ALTER TABLE sf_dispatch_plan DROP COLUMN imported_flag;
ALTER TABLE sf_component_plan DROP COLUMN imported_flag;
ALTER TABLE sf_supervision_agreement DROP COLUMN maintenance_status;
COMMIT;
