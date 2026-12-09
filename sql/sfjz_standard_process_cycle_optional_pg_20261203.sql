-- 标准周期改选填：仅放开本列非空约束，现有数据、默认值和数值范围约束保持。
BEGIN;
DO $$ BEGIN
    IF current_database() <> 'sfjzcms_dev' OR current_schema() <> 'public' THEN
        RAISE EXCEPTION '目标必须为sfjzcms_dev.public';
    END IF;
END $$;
ALTER TABLE public.sf_standard_process_template ALTER COLUMN standard_cycle DROP NOT NULL;
COMMENT ON COLUMN public.sf_standard_process_template.standard_cycle
    IS '标准周期，单位天，选填；未填为NULL，填写时非负且最多两位小数';
COMMIT;
