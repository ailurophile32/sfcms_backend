-- 开发库标准周期改为varchar字符串，不使用text；不限定小数位，空值保持NULL。
BEGIN;
SET LOCAL lock_timeout = '5s';
DO $$ BEGIN
    IF current_database() <> 'sfjzcms_dev' OR current_schema() <> 'public' THEN
        RAISE EXCEPTION '目标必须为sfjzcms_dev.public';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns
        WHERE table_schema='public' AND table_name='sf_standard_process_template'
        AND column_name='standard_cycle' AND data_type IN ('numeric','character varying')) THEN
        RAISE EXCEPTION '标准周期原字段类型不符，停止迁移';
    END IF;
END $$;
ALTER TABLE public.sf_standard_process_template
    DROP CONSTRAINT IF EXISTS sf_standard_process_template_standard_cycle_check;
ALTER TABLE public.sf_standard_process_template
    ALTER COLUMN standard_cycle TYPE varchar USING standard_cycle::varchar;
COMMENT ON COLUMN public.sf_standard_process_template.standard_cycle
    IS '标准周期天数字符串，选填；未填为NULL，保留小数内容';
COMMIT;
