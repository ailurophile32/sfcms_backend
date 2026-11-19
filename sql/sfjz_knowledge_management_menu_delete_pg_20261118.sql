-- PostgreSQL：清理“资料与知识管理”目录的角色授权，然后物理删除目录。
-- 仅交付脚本，未执行。执行前核对目标环境、实例、数据库及 public 结构。
-- 范围：名称精确匹配、顶级、M 类型且 del_flag = '0' 的唯一目录。
-- 保留同名已逻辑删除历史；不删除子菜单及业务数据。有任何子菜单时中止。
-- 重复执行时，目标已不存在会报错中止，不会删除其它记录。
-- 必须在同一连接执行。临时备份在提交后保留，断开连接后消失；
-- 如需断开连接后恢复，执行前先导出该菜单及对应 sys_role_menu 记录。
-- 提交前可 ROLLBACK；提交后同一连接可执行配套 rollback 脚本。
-- 任一步报错后执行 ROLLBACK，不要跳过错误继续执行。

SELECT current_database() AS target_database,
       inet_server_addr() AS server_address,
       inet_server_port() AS server_port,
       current_user AS execution_user;

BEGIN;

SET LOCAL lock_timeout = '5s';
LOCK TABLE public.sys_menu, public.sys_role_menu
    IN SHARE ROW EXCLUSIVE MODE;

CREATE TEMP TABLE bak_knowledge_menu AS
SELECT *
FROM public.sys_menu
WHERE menu_name = '资料与知识管理'
  AND menu_type = 'M'
  AND parent_id = 0
  AND del_flag = '0';

CREATE TEMP TABLE bak_knowledge_role_menu AS
SELECT rm.*
FROM public.sys_role_menu rm
JOIN bak_knowledge_menu m ON m.menu_id = rm.menu_id;

DO $$
BEGIN
    IF (SELECT count(*) FROM bak_knowledge_menu) <> 1 THEN
        RAISE EXCEPTION '目标目录不存在或名称重复，已中止，请按 menu_id 核对';
    END IF;

    -- 包括已逻辑删除的子菜单，避免留下悬空父级。
    IF EXISTS (
        SELECT 1
        FROM public.sys_menu child
        JOIN bak_knowledge_menu m ON child.parent_id = m.menu_id
    ) THEN
        RAISE EXCEPTION '该目录仍有子菜单，已中止，需先处理子菜单';
    END IF;
END $$;

SELECT menu_id, menu_name, path, status
FROM bak_knowledge_menu;

-- 1. 清理所有角色对该目录的授权。
DELETE FROM public.sys_role_menu
WHERE menu_id IN (SELECT menu_id FROM bak_knowledge_menu)
RETURNING role_id, menu_id;

-- 2. 物理删除目录。
DELETE FROM public.sys_menu
WHERE menu_id IN (SELECT menu_id FROM bak_knowledge_menu)
RETURNING menu_id, menu_name;

-- 两项都应为 0。
SELECT
    (SELECT count(*) FROM public.sys_menu
     WHERE menu_id IN (SELECT menu_id FROM bak_knowledge_menu))
        AS remaining_menus,
    (SELECT count(*) FROM public.sys_role_menu
     WHERE menu_id IN (SELECT menu_id FROM bak_knowledge_menu))
        AS remaining_role_permissions;

COMMIT;
