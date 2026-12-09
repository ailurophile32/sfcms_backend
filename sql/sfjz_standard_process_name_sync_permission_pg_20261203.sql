-- 名称同步独立权限；不执行真实业务改名、不修改字典value，不自动授权普通角色。
BEGIN;
SET LOCAL lock_timeout='5s';
DO $$
DECLARE page_id bigint; action_id bigint;
BEGIN
    IF current_database()<>'sfjzcms_dev' OR current_schema()<>'public' THEN
        RAISE EXCEPTION '目标必须为sfjzcms_dev.public';
    END IF;
    LOCK TABLE public.sys_menu IN SHARE ROW EXCLUSIVE MODE;
    SELECT menu_id INTO STRICT page_id FROM public.sys_menu WHERE perms='basicSettings:standardProcessTemplate:list';
    IF NOT EXISTS(SELECT 1 FROM public.sys_menu WHERE perms='basicSettings:standardProcessTemplate:sync') THEN
        SELECT coalesce(max(menu_id),0)+1 INTO action_id FROM public.sys_menu;
        INSERT INTO public.sys_menu(menu_id,menu_name,parent_id,order_num,path,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time,remark)
        VALUES(action_id,'见证点模板名称同步',page_id,6,'#',1,0,'F','0','0','basicSettings:standardProcessTemplate:sync','#','admin',current_timestamp,'标准工序名称同步权限20261203');
    ELSIF NOT EXISTS(SELECT 1 FROM public.sys_menu WHERE perms='basicSettings:standardProcessTemplate:sync' AND parent_id=page_id AND menu_type='F') THEN
        RAISE EXCEPTION '已有同步权限归属不符';
    END IF;
END $$;
COMMIT;
