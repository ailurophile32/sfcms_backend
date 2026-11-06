-- ============================================================================
-- 页面样式设置数据库回滚脚本（PostgreSQL）
--
-- 适用库：sfjzcms、sfjzcms_clean、sfjzcms_test
-- 内容：
--   1. 删除页面样式设置相关角色菜单授权（sys_role_menu）
--   2. 删除页面样式设置菜单及按钮权限（sys_menu）
--   3. 删除用户页面样式设置个人偏好表（sys_user_page_style_preference）
-- ============================================================================

BEGIN;
SET LOCAL lock_timeout = '10s';
SET LOCAL statement_timeout = '30s';
SET LOCAL search_path = pg_catalog, public;

DO $$
BEGIN
    IF current_database() NOT IN ('sfjzcms', 'sfjzcms_clean', 'sfjzcms_test') THEN
        RAISE EXCEPTION 'Unexpected database: %', current_database();
    END IF;
END;
$$;

DELETE FROM public.sys_role_menu
WHERE menu_id IN (
    SELECT menu_id FROM public.sys_menu
    WHERE perms IN ('system:pageStyleSetting:view', 'system:pageStyleSetting:edit', 'system:pageStyleSetting:reset')
);

DELETE FROM public.sys_menu
WHERE perms IN ('system:pageStyleSetting:view', 'system:pageStyleSetting:edit', 'system:pageStyleSetting:reset');

DROP TABLE IF EXISTS public.sys_user_page_style_preference;

COMMIT;
