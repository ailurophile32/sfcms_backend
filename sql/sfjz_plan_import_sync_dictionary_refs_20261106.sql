-- 两类计划导入共用作业计划工序；补齐部套件菜单缺失的引用，不复制字典项。
-- PostgreSQL：按现有菜单权限、字典类型解析稳定 ID；测试库已有引用时保持原记录。
BEGIN;
INSERT INTO sf_dict_ref(dict_id,menu_id,create_by,create_time)
SELECT t.dict_id,m.menu_id,'admin',localtimestamp
FROM sf_dict_type t CROSS JOIN sys_menu m
WHERE t.dict_type='plan_process' AND t.del_flag='0' AND t.status='0'
  AND m.perms='planManagement:componentPlan:list' AND m.menu_type='C'
  AND t.menu_id IS DISTINCT FROM m.menu_id
  AND NOT EXISTS(SELECT 1 FROM sf_dict_ref r WHERE r.dict_id=t.dict_id AND r.menu_id=m.menu_id)
RETURNING ref_id,dict_id,menu_id;
COMMIT;
SELECT m.menu_id,t.dict_id,exists(SELECT 1 FROM sf_dict_ref r WHERE r.dict_id=t.dict_id AND r.menu_id=m.menu_id) AS referenced
FROM sys_menu m CROSS JOIN sf_dict_type t
WHERE m.perms='planManagement:componentPlan:list' AND m.menu_type='C' AND t.dict_type='plan_process' AND t.del_flag='0';
-- 回滚仅按本次 RETURNING 的 ref_id、dict_id、menu_id 定位新增引用；无新增的库不得删除原有引用。
-- 回滚前确认后续导入不再需要该引用，不删除任何字典类型或字典项。
-- 本次 sfjzcms 新增引用 [(275, 3, 152)]
-- 本次 sfjzcms_clean 新增引用 [(139, 3, 152)]
-- 本次 sfjzcms_test 新增引用 []
