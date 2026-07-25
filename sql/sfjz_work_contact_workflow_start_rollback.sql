-- 工作联系单示踪话题2回滚：只移除本话题新增的“发起流程”权限。

DELETE rm
FROM `sys_role_menu` rm
JOIN `sys_menu` m ON m.`menu_id` = rm.`menu_id`
WHERE m.`perms` = 'workContact:internalContact:start'
  AND m.`parent_id` = 2011;

DELETE FROM `sys_menu`
WHERE `perms` = 'workContact:internalContact:start'
  AND `parent_id` = 2011;
