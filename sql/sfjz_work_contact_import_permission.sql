-- 工作联系单草稿原子导入权限。
-- 约束：仅新增按钮权限，不自动授予任何角色。

INSERT INTO `sys_menu` (
  `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`,
  `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`
)
SELECT '工作联系单导入', 2011, 4, '#', '', '', '', 1, 0,
       'F', '0', '0', 'workContact:internalContact:import', '#', 'admin', sysdate(), '', NULL,
       'migration:sfjz_work_contact_import_permission:v1'
WHERE NOT EXISTS (
  SELECT 1 FROM `sys_menu`
  WHERE `parent_id` = 2011 AND `perms` = 'workContact:internalContact:import'
);
