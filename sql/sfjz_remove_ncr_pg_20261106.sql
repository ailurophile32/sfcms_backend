-- 全系统移除 NCR：仅删除六列，不清空业务单据、历史、附件或流程数据。
-- PostgreSQL；在显式指定的 sfjzcms / sfjzcms_clean / sfjzcms_test 中执行。
-- 发布顺序：维护窗口停止旧版本写入，部署移除 NCR 的前后端，再执行本脚本后恢复服务。
-- 可重复执行；不使用 CASCADE，遇到意外依赖或锁超时整库事务回滚。
-- 恢复：删列及其值不可由反向 DDL 恢复。执行前应保全数据库备份；需要恢复时，
-- 从备份恢复到隔离库，再按业务主键恢复列定义与列值，并配套回退应用版本。
BEGIN;
SET LOCAL lock_timeout = '10s';
SET LOCAL statement_timeout = '120s';

DO $$
BEGIN
    IF current_database() NOT IN ('sfjzcms', 'sfjzcms_clean', 'sfjzcms_test') THEN
        RAISE EXCEPTION '非授权目标数据库：%', current_database();
    END IF;
END $$;

LOCK TABLE public.sf_rca_report, public.sf_internal_witness_plan,
    public.sf_kb_document, public.sf_work_contact IN ACCESS EXCLUSIVE MODE;

-- 在同一事务中比较删列前后的行数，不改变主键、状态和其他业务值。
CREATE TEMP TABLE ncr_removal_row_counts ON COMMIT DROP AS
SELECT 'sf_rca_report'::text AS table_name, count(*) AS row_count FROM public.sf_rca_report
UNION ALL SELECT 'sf_internal_witness_plan', count(*) FROM public.sf_internal_witness_plan
UNION ALL SELECT 'sf_kb_document', count(*) FROM public.sf_kb_document
UNION ALL SELECT 'sf_work_contact', count(*) FROM public.sf_work_contact;

SELECT current_database() AS database_name, table_name, column_name, data_type,
    character_maximum_length, is_nullable, column_default
FROM information_schema.columns
WHERE table_schema = 'public' AND (table_name, column_name) IN (
    ('sf_rca_report', 'has_ncr'), ('sf_rca_report', 'ncr_no'),
    ('sf_internal_witness_plan', 'ncr_no'), ('sf_kb_document', 'ncr_no'),
    ('sf_work_contact', 'involves_factory_ncr'), ('sf_work_contact', 'factory_ncr_no'))
ORDER BY table_name, column_name;

ALTER TABLE public.sf_rca_report DROP COLUMN IF EXISTS has_ncr, DROP COLUMN IF EXISTS ncr_no;
ALTER TABLE public.sf_internal_witness_plan DROP COLUMN IF EXISTS ncr_no;
ALTER TABLE public.sf_kb_document DROP COLUMN IF EXISTS ncr_no;
ALTER TABLE public.sf_work_contact DROP COLUMN IF EXISTS involves_factory_ncr,
    DROP COLUMN IF EXISTS factory_ncr_no;

DO $$
DECLARE expected record; actual bigint;
BEGIN
    FOR expected IN SELECT * FROM ncr_removal_row_counts LOOP
        EXECUTE format('SELECT count(*) FROM public.%I', expected.table_name) INTO actual;
        IF actual <> expected.row_count THEN
            RAISE EXCEPTION '业务行数变化：%', expected.table_name;
        END IF;
    END LOOP;
    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = 'public' AND (table_name, column_name) IN (
            ('sf_rca_report', 'has_ncr'), ('sf_rca_report', 'ncr_no'),
            ('sf_internal_witness_plan', 'ncr_no'), ('sf_kb_document', 'ncr_no'),
            ('sf_work_contact', 'involves_factory_ncr'), ('sf_work_contact', 'factory_ncr_no'))
    ) THEN
        RAISE EXCEPTION '仍存在 NCR 字段';
    END IF;
END $$;

SELECT current_database() AS database_name, table_name, row_count
FROM ncr_removal_row_counts ORDER BY table_name;
COMMIT;
