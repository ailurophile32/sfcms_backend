-- 两类计划确认导入：每次保存独立计划；草稿状态与成功导入来源。
-- PostgreSQL；在显式指定的目标库中执行，不包含 USE 或跨库写入。
BEGIN;
ALTER TABLE sf_dispatch_plan ADD COLUMN IF NOT EXISTS imported_flag smallint NOT NULL DEFAULT 0 CHECK (imported_flag IN (0,1));
ALTER TABLE sf_component_plan ADD COLUMN IF NOT EXISTS imported_flag smallint NOT NULL DEFAULT 0 CHECK (imported_flag IN (0,1));
ALTER TABLE sf_supervision_agreement ADD COLUMN IF NOT EXISTS maintenance_status smallint NOT NULL DEFAULT 1 CHECK (maintenance_status IN (0,1));
COMMENT ON COLUMN sf_dispatch_plan.imported_flag IS '成功确认导入来源：0其他来源，1导入计划';
COMMENT ON COLUMN sf_component_plan.imported_flag IS '成功确认导入来源：0其他来源，1导入计划';
COMMENT ON COLUMN sf_supervision_agreement.maintenance_status IS '维护状态：0待完善草稿，1已完善';
UPDATE sf_dispatch_plan p SET imported_flag=1 WHERE imported_flag=0 AND EXISTS (SELECT 1 FROM sf_dispatch_import_log l WHERE l.plan_id=p.plan_id AND l.import_status='0');
-- 部套件原入口仅支持文件导入创建；非空来源文件名可证明导入来源。
UPDATE sf_component_plan SET imported_flag=1 WHERE imported_flag=0 AND nullif(trim(source_file_name),'') IS NOT NULL;
DROP INDEX IF EXISTS uk_sf_component_plan_month;
CREATE INDEX IF NOT EXISTS idx_sf_component_plan_month ON sf_component_plan(plan_month,del_flag);
-- 保留原手工维护判重维度，增加工区，避免阻断不同工区的有效导入行。
DROP INDEX IF EXISTS uk_sf_cpd_unique;
CREATE UNIQUE INDEX uk_sf_cpd_unique ON sf_component_plan_detail(plan_id,job_no,ref_drawing_no,component_name,process_name,start_date,work_area,del_flag);
CREATE INDEX IF NOT EXISTS idx_sdp_import_latest ON sf_dispatch_plan(imported_flag,create_time DESC,plan_id DESC);
CREATE INDEX IF NOT EXISTS idx_scp_import_latest ON sf_component_plan(imported_flag,create_time DESC,plan_id DESC);
COMMIT;
-- 逐库核验字段、约束、索引及来源回填；不复制业务数据。
SELECT table_name,column_name,data_type,is_nullable,column_default FROM information_schema.columns WHERE table_schema='public' AND column_name IN ('imported_flag','maintenance_status');
SELECT indexname,indexdef FROM pg_indexes WHERE tablename IN ('sf_component_plan','sf_component_plan_detail','sf_dispatch_plan');
