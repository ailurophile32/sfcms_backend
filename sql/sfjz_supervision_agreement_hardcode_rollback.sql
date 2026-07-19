-- 监造协议台账硬编码治理回滚 SQL。
-- 只有下列检查无结果时，才允许恢复旧的单工号唯一索引。

SELECT factory_job_no_capacity, COUNT(*) AS duplicate_count
FROM sf_supervision_agreement
GROUP BY factory_job_no_capacity
HAVING COUNT(*) > 1;

ALTER TABLE sf_dict_type
  DROP INDEX uk_sf_dict_type_type;

ALTER TABLE sf_supervision_agreement
  ADD UNIQUE INDEX uk_sf_sa_job_no_capacity (
    factory_job_no_capacity
  );

ALTER TABLE sf_supervision_agreement
  DROP INDEX uk_sf_sa_active_job_project,
  DROP COLUMN active_unique_flag,
  MODIFY decompose_status char(1) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL
    COMMENT '见证计划分解情况，取业务字典默认项',
  MODIFY has_ab_witness char(1) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL
    COMMENT '是否含A、B类见证点，取sys_yes_no默认项';

UPDATE sf_dict_type
SET status = '0'
WHERE dict_type = 'sf_decompose_status';

UPDATE sf_dict_data d
JOIN sf_dict_type t ON t.dict_id = d.dict_id
JOIN sys_menu m ON m.menu_id = t.menu_id
SET d.is_default =
      CASE
        WHEN d.dict_value = '监造协议已签订' THEN 'Y'
        ELSE 'N'
      END,
    d.update_by = 'admin',
    d.update_time = sysdate()
WHERE m.perms = 'basicSettings:supervisionAgreement:list'
  AND t.dict_type = 'agreement_status';
