-- 回滚 sfjz_monthly_report_upgrade.sql：撤销本脚本创建的月报管理菜单、按钮及其角色关联，并删除两张月报表。
-- 删除表会丢失已编制的月报数据，执行前请先备份 sf_monthly_report 与 sf_monthly_report_staff。
START TRANSACTION;
SET @monthly_report_rollback_id := (SELECT m.menu_id FROM sys_menu m
  WHERE m.create_by = 'monthly_report_init' AND m.perms = 'statistics:monthlyReport:list'
    AND m.component = 'statistics/monthlyReport/index' LIMIT 1);
DELETE FROM sys_role_menu WHERE menu_id IN (
  SELECT menu_id FROM (SELECT menu_id FROM sys_menu
    WHERE menu_id = @monthly_report_rollback_id OR parent_id = @monthly_report_rollback_id) t);
DELETE FROM sys_menu WHERE parent_id = @monthly_report_rollback_id AND create_by = 'monthly_report_init';
DELETE FROM sys_menu WHERE menu_id = @monthly_report_rollback_id;
COMMIT;
SELECT CASE WHEN @monthly_report_rollback_id IS NULL THEN '未删除菜单：菜单非本脚本创建，请人工核对'
  ELSE '已撤销月报管理菜单、按钮及其角色关联' END AS rollback_result;

DROP TABLE IF EXISTS `sf_monthly_report_staff`;
DROP TABLE IF EXISTS `sf_monthly_report`;
