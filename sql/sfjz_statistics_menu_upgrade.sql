-- 统计菜单安装：只定义菜单，不自动授予业务角色。现有来源查询权限控制下钻。
-- 在维护窗口串行执行；ID严格取当前MAX+1，不占预留号段。无需变更任何业务表。
START TRANSACTION;
SET @statistics_exists := (SELECT COUNT(*) FROM sys_menu
  WHERE path = 'statistics' OR component = 'statistics/index' OR perms = 'statistics:list');
SET @statistics_next_id := (SELECT COALESCE(MAX(menu_id), 0) + 1 FROM sys_menu);
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name,
  is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
SELECT @statistics_next_id, '统计分析', 0, 20, 'statistics', 'statistics/index', '', '',
  1, 0, 'C', '0', '0', 'statistics:list', 'chart', 'statistics_init', NOW(), '', NULL,
  '统计分析首条见证量链路：sfjz_statistics_menu_upgrade'
WHERE @statistics_exists = 0;
COMMIT;
-- 若存在同路径但组件/权限不同的菜单，只报告冲突，不覆盖已配置菜单。
SELECT menu_id, path, component, perms,
  CASE WHEN path = 'statistics' AND component = 'statistics/index' AND perms = 'statistics:list'
       THEN '定义就绪；通过角色管理授权后重新登录'
       ELSE '菜单冲突：请核对，脚本未覆盖已有配置' END AS check_result
FROM sys_menu WHERE path = 'statistics' OR component = 'statistics/index' OR perms = 'statistics:list';
