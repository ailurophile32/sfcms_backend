-- 只撤销本次同步按钮；若已分配角色则拒绝自动回滚，避免删除用户后续授权。
BEGIN;
DO $$ BEGIN
    IF current_database()<>'sfjzcms_dev' OR current_schema()<>'public' THEN RAISE EXCEPTION '目标必须为sfjzcms_dev.public'; END IF;
    IF EXISTS(SELECT 1 FROM public.sys_role_menu r JOIN public.sys_menu m ON m.menu_id=r.menu_id WHERE m.perms='basicSettings:standardProcessTemplate:sync') THEN
        RAISE EXCEPTION '同步权限已有角色授权，拒绝自动回滚';
    END IF;
END $$;
DELETE FROM public.sys_menu WHERE perms='basicSettings:standardProcessTemplate:sync' AND remark='标准工序名称同步权限20261203';
COMMIT;
