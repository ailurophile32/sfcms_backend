-- 仅撤销本迁移创建的权限及角色关联，不影响同名既有权限。
DELETE rm FROM sys_role_menu rm
JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE m.perms = 'system:businessDict:import'
  AND m.remark = 'migration:sfjz_business_dict_item_import_permission:v1';

DELETE FROM sys_menu
WHERE perms = 'system:businessDict:import'
  AND remark = 'migration:sfjz_business_dict_item_import_permission:v1';
