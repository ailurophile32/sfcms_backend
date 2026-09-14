-- 监造协议台账硬编码治理升级 SQL。
-- 执行顺序：先确认重复检查无结果，再执行 DDL 和字典默认项更新。
-- sf_supervision_agreement.decompose_status：0=未分解，1=部分分解，2=已分解。
-- sf_supervision_agreement.has_ab_witness：0/N=否，1/Y=是。

SELECT factory_job_no_capacity, project_name, COUNT(*) AS duplicate_count
FROM sf_supervision_agreement
WHERE del_flag = '0'
GROUP BY factory_job_no_capacity, project_name
HAVING COUNT(*) > 1;

-- dictType 是业务字典的稳定标识，必须全局唯一；如有结果，先合并字典及引用关系。
SELECT dict_type, COUNT(*) AS duplicate_count
FROM sf_dict_type
WHERE del_flag = '0'
GROUP BY dict_type
HAVING COUNT(*) > 1;

SELECT decompose_status, COUNT(*) AS row_count
FROM sf_supervision_agreement
WHERE COALESCE(TRIM(decompose_status), '') NOT IN ('0', '1', '2')
GROUP BY decompose_status;

SELECT has_ab_witness, COUNT(*) AS row_count
FROM sf_supervision_agreement
WHERE COALESCE(TRIM(CAST(has_ab_witness AS CHAR)), '') NOT IN ('', '0', '1', 'Y', 'N', 'y', 'n')
GROUP BY has_ab_witness;

UPDATE sf_supervision_agreement
SET has_ab_witness = CASE
  WHEN UPPER(TRIM(CAST(has_ab_witness AS CHAR))) IN ('Y', '1') THEN '1'
  ELSE '0'
END;

ALTER TABLE sf_dict_type
  ADD UNIQUE INDEX uk_sf_dict_type_type (dict_type, del_flag);

ALTER TABLE sf_supervision_agreement
  ADD COLUMN active_unique_flag tinyint
    GENERATED ALWAYS AS (CASE WHEN del_flag = '0' THEN 1 ELSE NULL END) STORED
    COMMENT '有效记录唯一约束标记';

ALTER TABLE sf_supervision_agreement
  ADD UNIQUE INDEX uk_sf_sa_active_job_project (
    factory_job_no_capacity,
    project_name,
    active_unique_flag
  ) COMMENT '有效台账联合唯一识别口径';

ALTER TABLE sf_supervision_agreement
  DROP INDEX uk_sf_sa_job_no_capacity,
  MODIFY decompose_status char(1) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '0'
    COMMENT '见证计划分解情况：0未分解 1部分分解 2已分解',
  MODIFY has_ab_witness tinyint unsigned NOT NULL DEFAULT 0
    COMMENT '是否含A、B类见证点（0否 1是）';

UPDATE sf_dict_type
SET status = '1'
WHERE dict_type = 'sf_decompose_status'
  AND del_flag = '0';

UPDATE sf_dict_data d
JOIN sf_dict_type t ON t.dict_id = d.dict_id
JOIN sys_menu m ON m.menu_id = t.menu_id
SET d.is_default = 0,
    d.update_by = 'admin',
    d.update_time = sysdate()
WHERE m.perms = 'basicSettings:supervisionAgreement:list'
  AND t.dict_type = 'agreement_status'
  AND t.del_flag = '0'
  AND d.del_flag = '0';
