-- PostgreSQL：恢复配套删除脚本备份的目录及角色授权。
-- 仅交付脚本，未执行。仅在删除脚本已成功 COMMIT 且原连接未关闭时执行。
-- 临时备份不存在时会报错；已断开连接须使用执行前导出的备份恢复。
-- 不覆盖其它新增数据；主键冲突或其它错误时执行 ROLLBACK 并核对。
-- 不使用 ON CONFLICT DO NOTHING，避免将冲突静默视为恢复成功。

BEGIN;

SET LOCAL lock_timeout = '5s';
LOCK TABLE public.sys_menu, public.sys_role_menu
    IN SHARE ROW EXCLUSIVE MODE;

INSERT INTO public.sys_menu
SELECT * FROM pg_temp.bak_knowledge_menu;

INSERT INTO public.sys_role_menu
SELECT * FROM pg_temp.bak_knowledge_role_menu;

-- restored_menus 应为 1，restored_role_permissions 应等于 backed_up_role_permissions。
SELECT
    (SELECT count(*) FROM public.sys_menu m
     JOIN pg_temp.bak_knowledge_menu b ON b.menu_id = m.menu_id)
        AS restored_menus,
    (SELECT count(*) FROM public.sys_role_menu rm
     JOIN pg_temp.bak_knowledge_role_menu b
       ON b.role_id = rm.role_id AND b.menu_id = rm.menu_id)
        AS restored_role_permissions,
    (SELECT count(*) FROM pg_temp.bak_knowledge_role_menu)
        AS backed_up_role_permissions;

COMMIT;
