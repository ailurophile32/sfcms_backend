-- 见证通知管理菜单及功能权限定义。
-- 约束：仅创建菜单定义，不向任何角色自动授权。
-- 已存在 path='witness-notice' 且组件不是本业务页面时，本脚本不写入并返回冲突信息。

SET @witness_notice_conflict_menu_id := (
  SELECT menu_id
  FROM sys_menu
  WHERE path = 'witness-notice'
    AND component <> 'planManagement/witnessNotice/index'
  LIMIT 1
);
SET @witness_notice_menu_id := (
  SELECT menu_id
  FROM sys_menu
  WHERE menu_type = 'C'
    AND (perms = 'planManagement:witnessNotice:list'
      OR component = 'planManagement/witnessNotice/index')
  LIMIT 1
);

SELECT CASE
  WHEN @witness_notice_conflict_menu_id IS NULL THEN '可执行'
  ELSE CONCAT('未执行：path=witness-notice 与菜单 ID ', @witness_notice_conflict_menu_id, ' 冲突')
END AS witness_notice_permission_check;

START TRANSACTION;

INSERT INTO sys_menu (
  menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
  menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark
)
SELECT '见证通知管理', 0, 5, 'witness-notice', 'planManagement/witnessNotice/index', '', '', 1, 0,
       'C', '0', '0', 'planManagement:witnessNotice:list', 'form', 'admin', NOW(), '', NULL,
       '见证通知管理菜单'
WHERE @witness_notice_conflict_menu_id IS NULL
  AND @witness_notice_menu_id IS NULL;

SET @witness_notice_menu_id := (
  SELECT menu_id
  FROM sys_menu
  WHERE menu_type = 'C'
    AND (perms = 'planManagement:witnessNotice:list'
      OR component = 'planManagement/witnessNotice/index')
  LIMIT 1
);

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
SELECT '见证通知查询', @witness_notice_menu_id, 1, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:witnessNotice:query', '#', 'admin', NOW(), '', NULL, '见证通知管理菜单'
WHERE @witness_notice_conflict_menu_id IS NULL AND @witness_notice_menu_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'planManagement:witnessNotice:query');
INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
SELECT '见证通知新增', @witness_notice_menu_id, 2, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:witnessNotice:add', '#', 'admin', NOW(), '', NULL, '见证通知管理菜单'
WHERE @witness_notice_conflict_menu_id IS NULL AND @witness_notice_menu_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'planManagement:witnessNotice:add');
INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
SELECT '见证通知修改', @witness_notice_menu_id, 3, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:witnessNotice:edit', '#', 'admin', NOW(), '', NULL, '见证通知管理菜单'
WHERE @witness_notice_conflict_menu_id IS NULL AND @witness_notice_menu_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'planManagement:witnessNotice:edit');
INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
SELECT '见证通知删除', @witness_notice_menu_id, 4, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:witnessNotice:remove', '#', 'admin', NOW(), '', NULL, '见证通知管理菜单'
WHERE @witness_notice_conflict_menu_id IS NULL AND @witness_notice_menu_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'planManagement:witnessNotice:remove');
INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
SELECT '见证通知复制', @witness_notice_menu_id, 5, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:witnessNotice:copy', '#', 'admin', NOW(), '', NULL, '见证通知管理菜单'
WHERE @witness_notice_conflict_menu_id IS NULL AND @witness_notice_menu_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'planManagement:witnessNotice:copy');
INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
SELECT '见证通知单导出', @witness_notice_menu_id, 6, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:witnessNotice:print', '#', 'admin', NOW(), '', NULL, '见证通知管理菜单'
WHERE @witness_notice_conflict_menu_id IS NULL AND @witness_notice_menu_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'planManagement:witnessNotice:print');
INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
SELECT '见证通知导出', @witness_notice_menu_id, 7, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:witnessNotice:export', '#', 'admin', NOW(), '', NULL, '见证通知管理菜单'
WHERE @witness_notice_conflict_menu_id IS NULL AND @witness_notice_menu_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'planManagement:witnessNotice:export');

COMMIT;

-- 回滚 SQL（仅限尚未在角色管理中手工分配这些菜单时执行）：
-- DELETE FROM sys_menu WHERE parent_id = @witness_notice_menu_id AND remark = '见证通知管理菜单';
-- DELETE FROM sys_menu WHERE menu_id = @witness_notice_menu_id AND remark = '见证通知管理菜单';
