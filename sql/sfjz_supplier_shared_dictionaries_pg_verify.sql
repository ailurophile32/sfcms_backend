-- 独立只读核验，不限制数据库名；升级后应为六行，每个供方菜单两行，旧字典有效数量均为0。
BEGIN READ ONLY;
SET LOCAL search_path = public, pg_temp;
SELECT current_database(), inet_server_addr(), inet_server_port(), current_schema();
SELECT m.menu_id, m.menu_name, m.perms, t.dict_type, t.dict_id, r.ref_id
FROM sys_menu m CROSS JOIN sf_dict_type t
LEFT JOIN sf_dict_ref r ON r.menu_id = m.menu_id AND r.dict_id = t.dict_id
WHERE m.menu_type = 'C' AND m.status = '0' AND m.perms IN (
    'planManagement:supplierNuclearQualityPlan:list',
    'planManagement:supplierWitnessPlan:list',
    'planManagement:supplierWitnessNotice:list')
  AND t.dict_type IN ('plan_process', 'witness_point') AND t.status = '0' AND t.del_flag = '0'
ORDER BY m.menu_id, t.dict_type;
SELECT t.dict_type, count(*) FILTER (WHERE t.del_flag = '0') AS active_types,
    (SELECT count(*) FROM sf_dict_data d WHERE d.dict_id = t.dict_id AND d.del_flag = '0') AS active_items,
    (SELECT count(*) FROM sf_dict_ref r WHERE r.dict_id = t.dict_id) AS remaining_refs
FROM sf_dict_type t
WHERE t.dict_type IN ('customer_witness_process', 'customer_witness_point')
GROUP BY t.dict_id, t.dict_type ORDER BY t.dict_type;
SELECT (SELECT shared_items_digest FROM sfjz_supplier_dict_backup_20261123.state) =
    md5(coalesce(string_agg(to_jsonb(d)::text, '|' ORDER BY d.dict_code), '')) AS shared_items_unchanged
FROM sf_dict_data d JOIN sf_dict_type t USING (dict_id)
WHERE t.dict_type IN ('plan_process', 'witness_point') AND t.del_flag = '0';
COMMIT;
