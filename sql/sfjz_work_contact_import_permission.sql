-- 工作联系单草稿原子导入权限。
-- 约束：仅新增按钮权限，不自动授予任何角色。

SET @work_contact_menu_id := (SELECT `menu_id` FROM `sys_menu` WHERE `perms` = 'workContact:internalContact:list' OR `component` = 'workContact/index' OR (`menu_name` = '?????' AND `path` = 'work-contact') ORDER BY CASE WHEN `perms` = 'workContact:internalContact:list' OR `component` = 'workContact/index' THEN 0 ELSE 1 END, `menu_id` DESC LIMIT 1);
INSERT INTO `sys_menu` (
  `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`,
  `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`
)
SELECT '工作联系单导入', @work_contact_menu_id, 4, '#', '', '', '', 1, 0,
       'F', '0', '0', 'workContact:internalContact:import', '#', 'admin', sysdate(), '', NULL,
       'migration:sfjz_work_contact_import_permission:v1'
WHERE NOT EXISTS (
  SELECT 1 FROM `sys_menu`
  WHERE `parent_id` = @work_contact_menu_id AND `perms` = 'workContact:internalContact:import'
);
