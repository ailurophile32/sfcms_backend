-- 回滚工作联系单草稿导入权限。

SET @work_contact_menu_id := (SELECT `menu_id` FROM `sys_menu` WHERE `perms` = 'workContact:internalContact:list' OR `component` = 'workContact/index' OR (`menu_name` = '?????' AND `path` = 'work-contact') ORDER BY CASE WHEN `perms` = 'workContact:internalContact:list' OR `component` = 'workContact/index' THEN 0 ELSE 1 END, `menu_id` DESC LIMIT 1);
DELETE rm
FROM `sys_role_menu` rm
JOIN `sys_menu` m ON m.`menu_id` = rm.`menu_id`
WHERE m.`parent_id` = @work_contact_menu_id
  AND m.`remark` = 'migration:sfjz_work_contact_import_permission:v1'
  AND m.`perms` = 'workContact:internalContact:import';

DELETE FROM `sys_menu`
WHERE `parent_id` = @work_contact_menu_id
  AND `remark` = 'migration:sfjz_work_contact_import_permission:v1'
  AND `perms` = 'workContact:internalContact:import';
