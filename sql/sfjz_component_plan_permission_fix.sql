-- 部套件计划缺失导出权限补齐。
-- 约束：仅创建菜单定义，不向任何角色自动授权；请在角色管理中按需分配。

START TRANSACTION;

SET @component_plan_menu_id := (
  SELECT menu_id
  FROM sys_menu
  WHERE menu_type = 'C'
    AND (perms = 'planManagement:componentPlan:list'
      OR component = 'planManagement/componentPlan/index')
  LIMIT 1
);

INSERT INTO sys_menu (
  menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
  menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark
)
SELECT '部套件计划导出', @component_plan_menu_id, 6, '#', '', '', '', 1, 0,
       'F', '0', '0', 'planManagement:componentPlan:export', '#', 'admin', NOW(), '', NULL,
       '部套件计划权限补齐'
WHERE @component_plan_menu_id IS NOT NULL
  AND NOT EXISTS (
    SELECT 1 FROM sys_menu
    WHERE perms = 'planManagement:componentPlan:export'
  );

COMMIT;

-- 核对：查询结果应只返回一个、且 parent_id 为部套件计划菜单 ID 的导出权限。
SELECT menu_id, parent_id, menu_name, perms, status
FROM sys_menu
WHERE perms = 'planManagement:componentPlan:export';

-- 回滚 SQL（仅限尚未在角色管理中手工分配该菜单时执行）：
-- DELETE FROM sys_menu
-- WHERE perms = 'planManagement:componentPlan:export'
--   AND remark = '部套件计划权限补齐';
