-- 工作联系单示踪话题4：审核关闭、退回与管理员终止权限。
-- 约束：审核和退回仍由冻结快照与当前待办授权；本脚本仅增加受控终止入口，不自动授予角色。

SET @work_contact_menu_id := (SELECT `menu_id` FROM `sys_menu` WHERE `perms` = 'workContact:internalContact:list' OR `component` = 'workContact/index' OR (`menu_name` = '?????' AND `path` = 'work-contact') ORDER BY CASE WHEN `perms` = 'workContact:internalContact:list' OR `component` = 'workContact/index' THEN 0 ELSE 1 END, `menu_id` DESC LIMIT 1);

INSERT INTO `sys_menu` (
  `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`,
  `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`
)
SELECT '工作联系单终止流程', @work_contact_menu_id, 6, '#', '', '', '', 1, 0,
       'F', '0', '0', 'workContact:internalContact:terminate', '#', 'admin', sysdate(), '', NULL,
       'migration:sfjz_work_contact_close_permission:v1'
WHERE EXISTS (
    SELECT 1 FROM `sys_menu`
    WHERE `menu_id` = @work_contact_menu_id
      AND `component` = 'workContact/index'
  )
  AND NOT EXISTS (
    SELECT 1 FROM `sys_menu`
    WHERE `parent_id` = @work_contact_menu_id
      AND `perms` = 'workContact:internalContact:terminate'
  );

-- 角色管理按需显式授予；通用流程服务仍会校验当前用户是否为流程管理员。
