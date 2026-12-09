-- 可选恢复资产，不是正常部署步骤。仅用于撤销空表安装；绝不自动删除业务数据或后续角色授权。
SELECT current_database() AS target_database,'public' AS target_schema,
       inet_server_addr() AS server_address,current_user AS database_operator;
BEGIN;
SET LOCAL lock_timeout='5s';
SET LOCAL search_path=pg_catalog,public;
LOCK TABLE public.sys_menu,public.sys_role_menu IN SHARE ROW EXCLUSIVE MODE;
DO $$ BEGIN
    IF to_regclass('public.sf_standard_process_template') IS NOT NULL THEN
        IF EXISTS(SELECT 1 FROM public.sf_standard_process_template) THEN
            RAISE EXCEPTION '模板表已有数据（含逻辑删除记录），拒绝撤销安装';
        END IF;
    END IF;
    IF EXISTS(SELECT 1 FROM public.sys_menu WHERE perms LIKE 'basicSettings:standardProcessTemplate:%'
        AND remark IS DISTINCT FROM '标准工序模板通用安装20261204') THEN
        RAISE EXCEPTION '存在非本次通用安装创建的菜单，拒绝自动撤销';
    END IF;
    IF EXISTS(SELECT 1 FROM public.sys_role_menu r JOIN public.sys_menu m ON m.menu_id=r.menu_id
        WHERE m.remark='标准工序模板通用安装20261204' AND m.perms LIKE 'basicSettings:standardProcessTemplate:%') THEN
        RAISE EXCEPTION '菜单已有角色授权，拒绝自动撤销';
    END IF;
    IF EXISTS(SELECT 1 FROM public.sys_menu child JOIN public.sys_menu parent ON child.parent_id=parent.menu_id
        WHERE parent.remark='标准工序模板通用安装20261204' AND parent.perms LIKE 'basicSettings:standardProcessTemplate:%'
          AND child.remark IS DISTINCT FROM '标准工序模板通用安装20261204') THEN
        RAISE EXCEPTION '安装菜单下已有其他菜单，拒绝自动撤销';
    END IF;
END $$;
DELETE FROM public.sys_menu
WHERE perms LIKE 'basicSettings:standardProcessTemplate:%' AND remark='标准工序模板通用安装20261204';
DROP TABLE IF EXISTS public.sf_standard_process_template;
COMMIT;
