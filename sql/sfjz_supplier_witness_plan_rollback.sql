START TRANSACTION;
SET @supplier_menu_id := (
  SELECT menu_id FROM sys_menu
  WHERE perms='planManagement:supplierWitnessPlan:list'
  LIMIT 1
);
-- 仅解除供方计划菜单对两个业务字典的引用，字典类型和字典项继续保留。
DELETE dict_ref FROM sf_dict_ref dict_ref
INNER JOIN sf_dict_type dict_type ON dict_type.dict_id=dict_ref.dict_id
WHERE dict_ref.menu_id=@supplier_menu_id
  AND dict_type.dict_type IN ('customer_witness_process', 'customer_witness_point');
DELETE rm FROM sys_role_menu rm INNER JOIN sys_menu m ON m.menu_id = rm.menu_id
WHERE m.perms LIKE 'planManagement:supplierWitnessPlan:%';
DELETE FROM sys_menu WHERE perms LIKE 'planManagement:supplierWitnessPlan:%';
DROP TABLE IF EXISTS sf_supplier_witness_plan_log;
DROP TABLE IF EXISTS sf_supplier_witness_plan;
ALTER TABLE sf_witness_notice DROP INDEX idx_sf_notice_supplier_plan;
ALTER TABLE sf_witness_notice DROP CHECK ck_sf_notice_single_plan_source;
ALTER TABLE sf_witness_notice DROP COLUMN supplier_plan_version;
ALTER TABLE sf_witness_notice DROP COLUMN supplier_plan_id;
COMMIT;
