-- ============================================================================
-- 个人菜单自定义排序（REQ-13）数据库核验脚本（PostgreSQL）
-- ============================================================================

SELECT current_database() AS database_name, current_schema() AS schema_name;

SELECT column_name, data_type, is_nullable, column_default
FROM information_schema.columns
WHERE table_schema = 'public'
  AND table_name = 'sys_user_menu_sort_preference'
ORDER BY ordinal_position;

SELECT conname AS constraint_name, contype AS constraint_type, pg_get_constraintdef(oid) AS definition
FROM pg_constraint
WHERE conrelid = to_regclass('public.sys_user_menu_sort_preference')
ORDER BY conname;

SELECT indexname, indexdef
FROM pg_indexes
WHERE schemaname = 'public'
  AND tablename = 'sys_user_menu_sort_preference'
ORDER BY indexname;

SELECT tgname AS trigger_name, pg_get_triggerdef(oid) AS definition
FROM pg_trigger
WHERE tgrelid = to_regclass('public.sys_user_menu_sort_preference')
  AND NOT tgisinternal
ORDER BY tgname;
