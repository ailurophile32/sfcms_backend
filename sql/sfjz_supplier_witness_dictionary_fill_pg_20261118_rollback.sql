-- 目标：47.120.64.188:15432 / sfjzcms_dev / public。
-- 用户已授权补齐来源质量计划415、416、417的W/H工序原文到供方工序及见证点字典。
-- 仅补缺失项，复用启用同名项；新编码高于本字典所有历史编码，单事务且可重复执行。
-- 仅回退本轮标记且未被供方计划/通知引用的新增项；不重置序列，不触碰原有项。
BEGIN;
SET LOCAL lock_timeout='10s';
SET LOCAL statement_timeout='30s';
SET LOCAL search_path=public,pg_temp;
DO $$ BEGIN IF current_database()<>'sfjzcms_dev' THEN RAISE EXCEPTION '错误目标库'; END IF; END $$;
SELECT dict_id FROM sf_dict_type WHERE dict_id IN(4,5) ORDER BY dict_id FOR UPDATE;
LOCK TABLE sf_supplier_witness_plan,sf_witness_notice IN SHARE ROW EXCLUSIVE MODE;
DO $$
BEGIN
  IF EXISTS (
    SELECT 1 FROM sf_dict_data d JOIN sf_supplier_witness_plan p ON p.del_flag='0' AND
      ((d.dict_id=5 AND p.plan_process=d.dict_value) OR (d.dict_id=4 AND p.witness_point=d.dict_value))
    WHERE d.remark='codex-supplier-dict-20261118-415-416-417' AND d.dict_id IN(4,5)
  ) OR EXISTS (
    SELECT 1 FROM sf_dict_data d JOIN sf_witness_notice n ON n.del_flag='0' AND n.category_type=1 AND
      ((d.dict_id=5 AND n.plan_process=d.dict_value) OR (d.dict_id=4 AND n.witness_point=d.dict_value))
    WHERE d.remark='codex-supplier-dict-20261118-415-416-417' AND d.dict_id IN(4,5)
  ) THEN RAISE EXCEPTION '新增字典项已被引用，拒绝自动回滚'; END IF;
END $$;
DELETE FROM sf_dict_data WHERE dict_id IN(4,5) AND remark='codex-supplier-dict-20261118-415-416-417' AND create_by='admin' AND create_user_id=1
RETURNING dict_code,dict_id,dict_label,dict_value;
COMMIT;
