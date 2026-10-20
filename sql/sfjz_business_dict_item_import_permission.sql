-- 业务数据字典项导入按钮权限；不自动授予角色。
-- 执行前确认当前 sys_menu 最大 menu_id；新 ID 使用当前最大值 + 1。
SET @dict_menu_id := (SELECT menu_id FROM sys_menu WHERE perms = 'system:businessDict:list' LIMIT 1);

INSERT INTO sys_menu
    (menu_id, menu_name, parent_id, order_num, path, component, query, route_name,
     is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
SELECT (SELECT COALESCE(MAX(menu_id), 0) + 1 FROM (SELECT menu_id FROM sys_menu) AS current_menu),
       '业务数据字典导入', @dict_menu_id, 6, '#', '', '', '', 1, 0,
       'F', '0', '0', 'system:businessDict:import', '#', 'admin', NOW(),
       'migration:sfjz_business_dict_item_import_permission:v1'
WHERE @dict_menu_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'system:businessDict:import');
