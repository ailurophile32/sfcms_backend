-- 工作联系单台账能力回滚：仅撤销本脚本新增的权限菜单和角色关联，不删除任何工作联系单或流程审计数据。

SET @work_contact_menu_id := 2011;

DELETE rm
FROM `sys_role_menu` rm
JOIN `sys_menu` m ON m.`menu_id` = rm.`menu_id`
WHERE m.`parent_id` = @work_contact_menu_id
  AND m.`remark` = 'migration:sfjz_work_contact_ledger_permission:v1'
  AND m.`perms` IN (
    'workContact:internalContact:remove',
    'workContact:internalContact:export',
    'workContact:internalContact:print'
  );

DELETE FROM `sys_menu`
WHERE `parent_id` = @work_contact_menu_id
  AND `remark` = 'migration:sfjz_work_contact_ledger_permission:v1'
  AND `perms` IN (
    'workContact:internalContact:remove',
    'workContact:internalContact:export',
    'workContact:internalContact:print'
  );
