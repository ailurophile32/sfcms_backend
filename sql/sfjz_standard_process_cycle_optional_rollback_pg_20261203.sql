-- 不自动补0；出现任意NULL周期时拒绝回滚，须先按真实业务值补齐。
BEGIN;
DO $$ BEGIN
    IF current_database() <> 'sfjzcms_dev' OR current_schema() <> 'public' THEN
        RAISE EXCEPTION '目标必须为sfjzcms_dev.public';
    END IF;
END $$;
LOCK TABLE public.sf_standard_process_template IN SHARE ROW EXCLUSIVE MODE;
DO $$ BEGIN
    IF EXISTS (SELECT 1 FROM public.sf_standard_process_template WHERE standard_cycle IS NULL) THEN
        RAISE EXCEPTION '存在空标准周期，拒绝恢复非空约束；请先按真实业务值补齐';
    END IF;
END $$;
ALTER TABLE public.sf_standard_process_template ALTER COLUMN standard_cycle SET NOT NULL;
COMMENT ON COLUMN public.sf_standard_process_template.standard_cycle IS '标准周期，单位天，非负，最多两位小数';
COMMIT;
