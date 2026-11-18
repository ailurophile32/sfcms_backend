-- 目标：47.120.64.188:15432 / sfjzcms_dev / public。
-- 用户已授权补齐来源质量计划415、416、417的W/H工序原文到供方工序及见证点字典。
-- 仅补缺失项，复用启用同名项；新编码高于本字典所有历史编码，单事务且可重复执行。
BEGIN;
SET LOCAL lock_timeout = '10s';
SET LOCAL statement_timeout = '30s';
SET LOCAL search_path = public, pg_temp;
DO $$
BEGIN
  IF current_database() <> 'sfjzcms_dev' THEN RAISE EXCEPTION '拒绝执行：目标库不是sfjzcms_dev'; END IF;
  IF NOT EXISTS (SELECT 1 FROM sys_user WHERE user_id=1 AND user_name='admin' AND status='0' AND del_flag='0') THEN
    RAISE EXCEPTION '维护账号admin(1)不可用';
  END IF;
  IF (SELECT count(*) FROM sf_dict_type WHERE (dict_id,dict_type) IN ((4,'customer_witness_point'),(5,'customer_witness_process'))
      AND menu_id=273 AND status='0' AND del_flag='0') <> 2 THEN RAISE EXCEPTION '供方字典归属或状态不符'; END IF;
END $$;
SELECT dict_id FROM sf_dict_type WHERE dict_id IN (4,5) ORDER BY dict_id FOR UPDATE;
SELECT plan_id FROM sf_nuclear_quality_plan WHERE plan_id IN (415,416,417) ORDER BY plan_id FOR SHARE;
DO $$
BEGIN
  IF (SELECT count(*) FROM sf_nuclear_quality_plan WHERE plan_id IN (415,416,417) AND plan_scope=1
      AND status=3 AND next_plan_id IS NULL AND del_flag='0') <> 3 THEN RAISE EXCEPTION '来源计划已变化，请重新核对'; END IF;
END $$;
CREATE TEMP TABLE sfjz_supplier_dict_candidates (ordinal integer, label text COLLATE "C", dict_id bigint, PRIMARY KEY(dict_id,label)) ON COMMIT DROP;
INSERT INTO sfjz_supplier_dict_candidates
SELECT v.ordinal,v.label,t.dict_id FROM (VALUES
    (1, '冷却器水压试验-B版'),
    (2, '开工先决条件检查'),
    (3, '焊接'),
    (4, '焊接外观,尺寸检查'),
    (5, '焊缝着色探伤'),
    (6, '防异物检查'),
    (7, '冷却器水压试验'),
    (8, '气密试验'),
    (9, '冷却器外形尺寸检查'),
    (10, '外观检查'),
    (11, '完工文件审查'),
    (12, '清理'),
    (13, '外观,安装尺寸检验'),
    (14, '完工文件(质量篇)审查')
) v(ordinal,label) CROSS JOIN (VALUES (4::bigint),(5::bigint)) t(dict_id);
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM sfjz_supplier_dict_candidates c JOIN sf_dict_data d ON d.dict_id=c.dict_id
       AND lower(btrim(d.dict_label) COLLATE "C")=lower(c.label) AND d.del_flag='0'
       GROUP BY c.dict_id,c.label HAVING count(*) FILTER (WHERE d.status='0') > 1) THEN
    RAISE EXCEPTION '存在多个启用同名字典项，不能自动补齐';
  END IF;
  IF EXISTS (SELECT 1 FROM sfjz_supplier_dict_candidates c JOIN sf_dict_data d ON d.dict_id=c.dict_id
       AND lower(btrim(d.dict_label) COLLATE "C")=lower(c.label) AND d.del_flag='0' AND d.status<>'0'
       WHERE NOT EXISTS (SELECT 1 FROM sf_dict_data a WHERE a.dict_id=c.dict_id AND a.del_flag='0' AND a.status='0'
         AND lower(btrim(a.dict_label) COLLATE "C")=lower(c.label))) THEN
    RAISE EXCEPTION '存在停用同名项，请人工核对后决定是否启用';
  END IF;
END $$;
CREATE TEMP TABLE sfjz_supplier_dict_created (dict_code bigint,dict_id bigint,dict_label text,dict_value text) ON COMMIT DROP;
WITH maxima AS (
  SELECT t.dict_id,coalesce(max(CASE WHEN d.dict_value COLLATE "C" ~ '^[0-9]+$' THEN d.dict_value::numeric END),0) max_value,
         coalesce(max(d.dict_sort),0) max_sort
  FROM sf_dict_type t LEFT JOIN sf_dict_data d ON d.dict_id=t.dict_id WHERE t.dict_id IN (4,5) GROUP BY t.dict_id
), missing AS (
  SELECT c.* FROM sfjz_supplier_dict_candidates c WHERE NOT EXISTS (
    SELECT 1 FROM sf_dict_data d WHERE d.dict_id=c.dict_id AND d.status='0' AND d.del_flag='0'
      AND lower(btrim(d.dict_label) COLLATE "C")=lower(c.label))
), numbered AS (
  SELECT m.*,row_number() OVER(PARTITION BY dict_id ORDER BY ordinal) rn FROM missing m
), inserted AS (
  INSERT INTO sf_dict_data (dict_id,dict_sort,dict_label,dict_value,is_default,status,del_flag,create_by,create_user_id,create_time,remark)
  SELECT n.dict_id,(x.max_sort+n.rn)::integer,n.label,(x.max_value+n.rn)::text,0,'0','0','admin',1,current_timestamp,
         'codex-supplier-dict-20261118-415-416-417'
  FROM numbered n JOIN maxima x ON x.dict_id=n.dict_id ORDER BY n.dict_id,n.ordinal
  RETURNING dict_code,dict_id,dict_label,dict_value
)
INSERT INTO sfjz_supplier_dict_created SELECT * FROM inserted;
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM sfjz_supplier_dict_candidates c WHERE NOT EXISTS (
    SELECT 1 FROM sf_dict_data d JOIN sf_dict_type t ON t.dict_id=d.dict_id
    WHERE d.dict_id=c.dict_id AND d.status='0' AND d.del_flag='0' AND t.status='0' AND t.del_flag='0'
      AND lower(btrim(d.dict_label) COLLATE "C")=lower(c.label))) THEN RAISE EXCEPTION '字典补齐核验失败，整批回滚'; END IF;
END $$;
SELECT count(*) AS inserted_count FROM sfjz_supplier_dict_created;
SELECT * FROM sfjz_supplier_dict_created ORDER BY dict_id,dict_code;
COMMIT;
