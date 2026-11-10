-- 回滚 sfjz_import_field_relax_upgrade_20261110.sql。仅在停止新功能写入后人工执行。
-- 注意：会删除 plan_start_text/plan_finish_text 及其中保存的原文，执行前必须备份：
--   CREATE TABLE bak_sf_dispatch_plan_detail_text_20261110 AS
--     SELECT detail_id,plan_start_text,plan_finish_text FROM sf_dispatch_plan_detail WHERE plan_start_text<>'' OR plan_finish_text<>'';
-- 遇到业务数据冲突直接中止，禁止通过删除业务数据恢复约束。
BEGIN;
DO $$ BEGIN
 IF EXISTS (SELECT 1 FROM sf_component_plan_detail WHERE char_length(ref_drawing_no)>100) THEN
  RAISE EXCEPTION '存在超过100字符的参考图号，禁止回滚';
 END IF;
 IF EXISTS (SELECT 1 FROM sf_component_plan_detail GROUP BY plan_id,job_no,ref_drawing_no,component_name,process_name,start_date,work_area,del_flag HAVING count(*)>1) THEN
  RAISE EXCEPTION '明细与旧唯一键冲突，禁止回滚';
 END IF;
 IF EXISTS (SELECT 1 FROM sf_dispatch_plan_detail WHERE plan_start_date IS NULL OR plan_finish_date IS NULL) THEN
  RAISE EXCEPTION '存在计划日期为空的生产调度明细，请先补齐日期后再回滚';
 END IF;
END $$;

DROP INDEX IF EXISTS uk_sf_cpd_unique;
ALTER TABLE sf_component_plan_detail ALTER COLUMN ref_drawing_no TYPE varchar(100) COLLATE public.sfjz_ai_ci;
CREATE UNIQUE INDEX uk_sf_cpd_unique ON sf_component_plan_detail(plan_id,job_no,ref_drawing_no,component_name,process_name,start_date,work_area,del_flag);

ALTER TABLE sf_dispatch_plan_detail DROP COLUMN IF EXISTS plan_start_text;
ALTER TABLE sf_dispatch_plan_detail DROP COLUMN IF EXISTS plan_finish_text;
ALTER TABLE sf_dispatch_plan_detail ALTER COLUMN plan_start_date SET NOT NULL;
ALTER TABLE sf_dispatch_plan_detail ALTER COLUMN plan_finish_date SET NOT NULL;
COMMIT;
