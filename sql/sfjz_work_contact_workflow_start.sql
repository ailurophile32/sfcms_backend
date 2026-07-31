-- 工作联系单示踪话题2：新增“发起流程”按钮权限。
-- 业务数据和流程数据继续复用 sf_work_contact、sys_workflow_instance、sys_workflow_task，
-- 不新增工作联系单状态或流程实例外键字段。

SET @work_contact_menu_id := (SELECT `menu_id` FROM `sys_menu` WHERE `perms` = 'workContact:internalContact:list' OR `component` = 'workContact/index' OR (`menu_name` = '?????' AND `path` = 'work-contact') ORDER BY CASE WHEN `perms` = 'workContact:internalContact:list' OR `component` = 'workContact/index' THEN 0 ELSE 1 END, `menu_id` DESC LIMIT 1);

INSERT INTO `sys_menu` (
  `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`,
  `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`
)
SELECT '工作联系单发起流程', @work_contact_menu_id, 4, '#', '', '', '', 1, 0,
       'F', '0', '0', 'workContact:internalContact:start', '#', 'admin', sysdate(), '', NULL,
       'migration:sfjz_work_contact_workflow_start:v1'
WHERE EXISTS (
    SELECT 1 FROM `sys_menu`
    WHERE `menu_id` = @work_contact_menu_id
      AND `component` = 'workContact/index'
  )
  AND NOT EXISTS (
    SELECT 1 FROM `sys_menu` WHERE `perms` = 'workContact:internalContact:start'
  );

-- 脚本不自动给角色扩张流程发起权限，由角色管理显式分配。
