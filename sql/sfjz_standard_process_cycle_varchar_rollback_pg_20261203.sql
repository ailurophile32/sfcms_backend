-- 仅在每个已有字符串均能无数值损失转回numeric(12,2)时回滚；绝不静默截断小数或补0。
-- 回滚恢复数值类型，其字符串书写形式（如前导0）不能保留；本脚本不自动执行。
BEGIN;
SET LOCAL lock_timeout = '5s';
DO $$ BEGIN
    IF current_database() <> 'sfjzcms_dev' OR current_schema() <> 'public' THEN
        RAISE EXCEPTION '目标必须为sfjzcms_dev.public';
    END IF;
END $$;
LOCK TABLE public.sf_standard_process_template IN SHARE ROW EXCLUSIVE MODE;
DO $$ BEGIN
    IF EXISTS (SELECT 1 FROM public.sf_standard_process_template WHERE standard_cycle IS NOT NULL
        AND CASE WHEN standard_cycle::varchar ~ '^[+]?[0-9]+([.][0-9]+)?$'
            THEN standard_cycle::numeric < 0 OR standard_cycle::numeric > 9999999999.99
                OR standard_cycle::numeric <> round(standard_cycle::numeric,2)
            ELSE true END) THEN
        RAISE EXCEPTION '存在无法无损恢复numeric(12,2)的周期字符串，拒绝回滚';
    END IF;
END $$;
ALTER TABLE public.sf_standard_process_template
    ALTER COLUMN standard_cycle TYPE numeric(12,2) USING standard_cycle::numeric(12,2);
ALTER TABLE public.sf_standard_process_template
    DROP CONSTRAINT IF EXISTS sf_standard_process_template_standard_cycle_check;
ALTER TABLE public.sf_standard_process_template
    ADD CONSTRAINT sf_standard_process_template_standard_cycle_check CHECK (standard_cycle >= 0);
COMMENT ON COLUMN public.sf_standard_process_template.standard_cycle
    IS '标准周期，单位天，选填；未填为NULL，填写时非负且最多两位小数';
COMMIT;
