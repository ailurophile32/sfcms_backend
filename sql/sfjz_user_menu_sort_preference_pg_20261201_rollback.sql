-- ============================================================================
-- 个人菜单自定义排序（REQ-13）数据库回滚脚本（PostgreSQL）
--
-- 执行前提：
--   1. 先回退或停止依赖 public.sys_user_menu_sort_preference 的后端版本。
--   2. 若线上已产生用户自定义菜单排序数据且需留档，执行前请先导出备份：
--      COPY public.sys_user_menu_sort_preference TO '/tmp/sys_user_menu_sort_preference_bak.csv' CSV HEADER;
-- 内容：删除 public.sys_user_menu_sort_preference 表及其约束、索引和触发器。
-- 可重复执行：是（幂等）
-- ============================================================================

BEGIN;
SET LOCAL lock_timeout = '10s';
SET LOCAL statement_timeout = '30s';
SET LOCAL search_path = pg_catalog, public;

DROP TABLE IF EXISTS public.sys_user_menu_sort_preference;

COMMIT;
