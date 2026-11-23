-- 核电见证序号：仅变更结构，不回填历史计划/通知。执行前明确目标实例/数据库并核对实际结构。
-- PostgreSQL；同一事务内完成，脚本幂等。不更改主键、唯一约束、外键或已有数据。
BEGIN;
DO $$
BEGIN
    IF to_regclass('public.sf_supplier_witness_plan') IS NULL
       OR to_regclass('public.sf_internal_witness_plan') IS NULL
       OR to_regclass('public.sf_witness_notice') IS NULL THEN
        RAISE EXCEPTION '目标库缺少见证计划/通知表，停止升级';
    END IF;
END $$;
ALTER TABLE public.sf_supplier_witness_plan ADD COLUMN IF NOT EXISTS serial_no varchar(100) DEFAULT NULL;
-- 如环境已有更长字段则不缩短；只扩容已存在的短字段。
DO $$
DECLARE table_name_value text;
BEGIN
    FOREACH table_name_value IN ARRAY ARRAY['sf_supplier_witness_plan','sf_witness_notice'] LOOP
        IF EXISTS (SELECT 1 FROM information_schema.columns c
                   WHERE c.table_schema='public' AND c.table_name=table_name_value AND c.column_name='serial_no'
                   AND c.data_type='character varying' AND c.character_maximum_length < 100) THEN
            EXECUTE format('ALTER TABLE public.%I ALTER COLUMN serial_no TYPE varchar(100)', table_name_value);
        END IF;
    END LOOP;
END $$;
COMMENT ON COLUMN public.sf_supplier_witness_plan.serial_no IS '来源核电质量计划明细序号，只读快照';
-- 前序查询按来源和工号读取有效计划，数字排序在服务端逐段执行。
CREATE INDEX IF NOT EXISTS idx_sf_iwp_nuclear_sequence
    ON public.sf_internal_witness_plan(source_plan_id, job_no)
    WHERE source_type=0 AND del_flag='0';
COMMIT;
