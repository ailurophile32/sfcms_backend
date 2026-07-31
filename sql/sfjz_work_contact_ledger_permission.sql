-- 工作联系单台账能力：受控软删除、导出和打印权限。
-- 约束：不自动向任何角色授权；打印为前端本地打印入口，仍由查询权限读取数据、打印权限控制按钮可用性。

SET @work_contact_menu_id := (SELECT `menu_id` FROM `sys_menu` WHERE `perms` = 'workContact:internalContact:list' OR `component` = 'workContact/index' OR (`menu_name` = '?????' AND `path` = 'work-contact') ORDER BY CASE WHEN `perms` = 'workContact:internalContact:list' OR `component` = 'workContact/index' THEN 0 ELSE 1 END, `menu_id` DESC LIMIT 1);

INSERT INTO `sys_menu` (
  `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`,
  `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`
)
SELECT '工作联系单删除', @work_contact_menu_id, 7, '#', '', '', '', 1, 0,
       'F', '0', '0', 'workContact:internalContact:remove', '#', 'admin', sysdate(), '', NULL,
       'migration:sfjz_work_contact_ledger_permission:v1'
WHERE EXISTS (
  SELECT 1 FROM `sys_menu` WHERE `menu_id` = @work_contact_menu_id AND `component` = 'workContact/index'
)
AND NOT EXISTS (
  SELECT 1 FROM `sys_menu` WHERE `parent_id` = @work_contact_menu_id AND `perms` = 'workContact:internalContact:remove'
);

INSERT INTO `sys_menu` (
  `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`,
  `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`
)
SELECT '工作联系单导出', @work_contact_menu_id, 8, '#', '', '', '', 1, 0,
       'F', '0', '0', 'workContact:internalContact:export', '#', 'admin', sysdate(), '', NULL,
       'migration:sfjz_work_contact_ledger_permission:v1'
WHERE EXISTS (
  SELECT 1 FROM `sys_menu` WHERE `menu_id` = @work_contact_menu_id AND `component` = 'workContact/index'
)
AND NOT EXISTS (
  SELECT 1 FROM `sys_menu` WHERE `parent_id` = @work_contact_menu_id AND `perms` = 'workContact:internalContact:export'
);

INSERT INTO `sys_menu` (
  `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`,
  `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`
)
SELECT '工作联系单打印', @work_contact_menu_id, 9, '#', '', '', '', 1, 0,
       'F', '0', '0', 'workContact:internalContact:print', '#', 'admin', sysdate(), '', NULL,
       'migration:sfjz_work_contact_ledger_permission:v1'
WHERE EXISTS (
  SELECT 1 FROM `sys_menu` WHERE `menu_id` = @work_contact_menu_id AND `component` = 'workContact/index'
)
AND NOT EXISTS (
  SELECT 1 FROM `sys_menu` WHERE `parent_id` = @work_contact_menu_id AND `perms` = 'workContact:internalContact:print'
);

-- 删除、导出和打印权限均由角色管理按需显式授予，脚本不扩张现有角色权限。
