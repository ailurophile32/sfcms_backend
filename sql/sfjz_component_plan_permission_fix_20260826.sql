-- ----------------------------------------------------------------------
-- 文件职责：部套件计划导入按钮权限标准化修复与角色授权
-- 约束条件：
-- 1. 确保 sys_menu 中存在权限标识为 'planManagement:componentPlan:import' 的标准按钮菜单
-- 2. 自动为已拥有部套件计划菜单权限的角色授予该导入权限，避免权限树勾选失效导致导入按钮置灰
-- ----------------------------------------------------------------------

START TRANSACTION;

SET @component_plan_menu_id := (
  SELECT menu_id FROM sys_menu
  WHERE menu_type = 'C'
    AND (perms = 'planManagement:componentPlan:list' OR component = 'planManagement/componentPlan/index')
  LIMIT 1
);

-- 1. 确保【部套件计划导入】按钮权限标准记录存在
INSERT INTO sys_menu (
  menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
  menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark
)
SELECT '部套件计划导入', @component_plan_menu_id, 5, '#', '', '', '', 1, 0,
       'F', '0', '0', 'planManagement:componentPlan:import', '#', 'admin', SYSDATE(), '', NULL,
       '部套件计划导入权限规范化'
WHERE @component_plan_menu_id IS NOT NULL
  AND NOT EXISTS (
    SELECT 1 FROM sys_menu WHERE perms = 'planManagement:componentPlan:import'
  );

-- 2. 自动为已拥有部套件计划菜单权限的角色授予导入权限
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, m.menu_id
FROM sys_role_menu rm
JOIN sys_menu m ON m.perms = 'planManagement:componentPlan:import'
WHERE rm.menu_id = @component_plan_menu_id
  AND NOT EXISTS (
    SELECT 1 FROM sys_role_menu exists_rm
    WHERE exists_rm.role_id = rm.role_id AND exists_rm.menu_id = m.menu_id
  );

COMMIT;

-- ----------------------------------------------------------------------
-- 回滚 SQL（执行回滚时单独运行以下内容）
-- ----------------------------------------------------------------------
-- START TRANSACTION;
-- SET @import_menu_id := (
--   SELECT menu_id FROM sys_menu
--   WHERE perms = 'planManagement:componentPlan:import'
--     AND remark = '部套件计划导入权限规范化'
--   LIMIT 1
-- );
-- DELETE FROM sys_role_menu WHERE menu_id = @import_menu_id;
-- DELETE FROM sys_menu WHERE menu_id = @import_menu_id;
-- COMMIT;
