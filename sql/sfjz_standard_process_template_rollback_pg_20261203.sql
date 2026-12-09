-- 仅在模板表无任何数据时允许结构回滚；有数据必须先备份并另行核定恢复方式。不自动执行。
BEGIN;
DO $$ BEGIN
    IF current_database() <> 'sfjzcms_dev' OR current_schema() <> 'public' THEN
        RAISE EXCEPTION '目标必须为sfjzcms_dev.public';
    END IF;
    IF to_regclass('public.sf_standard_process_template') IS NOT NULL THEN
        IF EXISTS (SELECT 1 FROM public.sf_standard_process_template) THEN
            RAISE EXCEPTION '模板表已有数据（含逻辑删除记录），拒绝自动回滚；请先备份';
        END IF;
    END IF;
END $$;
DELETE FROM public.sys_role_menu WHERE menu_id IN
    (SELECT menu_id FROM public.sys_menu WHERE perms LIKE 'basicSettings:standardProcessTemplate:%');
DELETE FROM public.sys_menu WHERE perms LIKE 'basicSettings:standardProcessTemplate:%';
DROP TABLE IF EXISTS public.sf_standard_process_template;
COMMIT;
