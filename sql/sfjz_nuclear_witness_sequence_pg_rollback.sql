-- 仅在停止使用新版代码、确认目标库并核对升级前结构后执行。
-- 旧通知字段为varchar(64)；供方新增列一旦有值禁止自动删除，先完成可恢复备份/人工迁移。
BEGIN;
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM public.sf_witness_notice WHERE length(serial_no)>64) THEN
        RAISE EXCEPTION '通知序号超过64字符，拒绝截断回滚';
    END IF;
    IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='public'
               AND table_name='sf_supplier_witness_plan' AND column_name='serial_no') THEN
        IF EXISTS (SELECT 1 FROM public.sf_supplier_witness_plan WHERE serial_no IS NOT NULL) THEN
            RAISE EXCEPTION '供方序号已有业务数据，拒绝删除；请先备份并人工迁移';
        END IF;
        ALTER TABLE public.sf_supplier_witness_plan DROP COLUMN serial_no;
    END IF;
END $$;
ALTER TABLE public.sf_witness_notice ALTER COLUMN serial_no TYPE varchar(64);
DROP INDEX IF EXISTS public.idx_sf_iwp_nuclear_sequence;
COMMIT;
