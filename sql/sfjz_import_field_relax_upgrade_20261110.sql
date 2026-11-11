-- 导入口径调整：参考图号放宽至1000字符；部套件明细唯一口径收敛为 工号+部件+工序；
-- 生产调度明细计划日期改为选填，并新增计划开始/完工原文保存非日期文字（如“已完工”）。
-- PostgreSQL；在显式指定的目标库中执行，不包含 USE 或跨库写入。回滚见 sfjz_import_field_relax_rollback_20261110.sql。
BEGIN;
-- 新三项唯一口径比旧口径更严，存在冲突时中止，由业务确认保留哪条后再执行。
DO $$ BEGIN
 IF EXISTS (SELECT 1 FROM sf_component_plan_detail GROUP BY plan_id,job_no,component_name,process_name,del_flag HAVING count(*)>1) THEN
  RAISE EXCEPTION '部套件计划明细存在 工号+部件+工序 重复记录，请先执行文件末尾的预检查询并清理后再升级';
 END IF;
END $$;

-- 未显式指定 COLLATE 时 PostgreSQL 会把列重置为默认排序规则，必须保留原大小写不敏感规则。
ALTER TABLE sf_component_plan_detail ALTER COLUMN ref_drawing_no TYPE varchar(1000) COLLATE public.sfjz_ai_ci;
DROP INDEX IF EXISTS uk_sf_cpd_unique;
CREATE UNIQUE INDEX uk_sf_cpd_unique ON sf_component_plan_detail(plan_id,job_no,component_name,process_name,del_flag);

ALTER TABLE sf_dispatch_plan_detail ALTER COLUMN plan_start_date DROP NOT NULL;
ALTER TABLE sf_dispatch_plan_detail ALTER COLUMN plan_finish_date DROP NOT NULL;
ALTER TABLE sf_dispatch_plan_detail ADD COLUMN IF NOT EXISTS plan_start_text varchar(100) COLLATE public.sfjz_ai_ci NOT NULL DEFAULT '';
ALTER TABLE sf_dispatch_plan_detail ADD COLUMN IF NOT EXISTS plan_finish_text varchar(100) COLLATE public.sfjz_ai_ci NOT NULL DEFAULT '';
COMMENT ON COLUMN sf_dispatch_plan_detail.plan_start_text IS '计划开始原文：导入单元格无法识别为日期时保存原文';
COMMENT ON COLUMN sf_dispatch_plan_detail.plan_finish_text IS '计划完工原文：导入单元格无法识别为日期时保存原文';
COMMIT;

-- 升级前预检（只读）：列出按新三项口径重复的部套件明细。
-- SELECT plan_id,job_no,component_name,process_name,del_flag,count(*),array_agg(detail_id ORDER BY detail_id)
--   FROM sf_component_plan_detail GROUP BY plan_id,job_no,component_name,process_name,del_flag HAVING count(*)>1;

-- 升级后核验：字段类型、可空性与唯一索引。
SELECT table_name,column_name,data_type,character_maximum_length,is_nullable,collation_name FROM information_schema.columns
 WHERE table_schema='public' AND ((table_name='sf_component_plan_detail' AND column_name='ref_drawing_no')
   OR (table_name='sf_dispatch_plan_detail' AND column_name IN ('plan_start_date','plan_finish_date','plan_start_text','plan_finish_text')));
SELECT indexname,indexdef FROM pg_indexes WHERE tablename='sf_component_plan_detail' AND indexname='uk_sf_cpd_unique';
