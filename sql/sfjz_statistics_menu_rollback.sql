-- 只撤销本脚本新建且未被后续编辑/增加子菜单的菜单；不触及执行前已存在的菜单。
START TRANSACTION;
SET @statistics_rollback_id := (SELECT m.menu_id FROM sys_menu m
  WHERE m.create_by = 'statistics_init' AND m.update_time IS NULL
    AND m.path = 'statistics' AND m.component = 'statistics/index' AND m.perms = 'statistics:list'
    AND m.remark = '统计分析首条见证量链路：sfjz_statistics_menu_upgrade'
    AND NOT EXISTS (SELECT 1 FROM sys_menu child WHERE child.parent_id = m.menu_id)
  LIMIT 1);
DELETE FROM sys_role_menu WHERE menu_id = @statistics_rollback_id;
DELETE FROM sys_menu WHERE menu_id = @statistics_rollback_id;
COMMIT;
SELECT CASE WHEN @statistics_rollback_id IS NULL THEN '未删除：菜单非本脚本创建、已编辑或存在子菜单，请人工核对'
  ELSE '已撤销本脚本创建的统计菜单及其角色关联' END AS rollback_result;
