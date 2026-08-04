-- 回滚工作联系单草稿导入权限。

DELETE rm
FROM `sys_role_menu` rm
JOIN `sys_menu` m ON m.`menu_id` = rm.`menu_id`
WHERE m.`parent_id` = 2011
  AND m.`remark` = 'migration:sfjz_work_contact_import_permission:v1'
  AND m.`perms` = 'workContact:internalContact:import';

DELETE FROM `sys_menu`
WHERE `parent_id` = 2011
  AND `remark` = 'migration:sfjz_work_contact_import_permission:v1'
  AND `perms` = 'workContact:internalContact:import';
