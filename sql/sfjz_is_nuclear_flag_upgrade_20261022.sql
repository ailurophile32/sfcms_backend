-- 监造协议台账、厂内见证计划新增“是否核电”（0否 1是）。
-- 口径：协议上的是否核电由用户维护；厂内见证计划从监造协议选取时带出协议值，从核电质量计划选取时为是。
-- 历史回填：协议按签订情况=4（核电MQCP）回填为是；厂内计划按来源=核电计划，或同工号有效协议的是否核电=是回填为是。
-- 执行顺序：必须先执行协议部分，厂内计划回填依赖协议新列。脚本可重复执行。

-- 1. 监造协议台账
SET @has_sa_is_nuclear := (SELECT COUNT(*) FROM information_schema.columns
  WHERE table_schema = DATABASE() AND table_name = 'sf_supervision_agreement' AND column_name = 'is_nuclear');
SET @sql := IF(@has_sa_is_nuclear = 0,
  'ALTER TABLE sf_supervision_agreement ADD COLUMN is_nuclear tinyint unsigned NOT NULL DEFAULT 0 COMMENT ''是否核电（0否 1是）'' AFTER product_type',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 仅首次加列时回填，避免重复执行覆盖用户后续手工维护的值。
SET @sql := IF(@has_sa_is_nuclear = 0,
  'UPDATE sf_supervision_agreement SET is_nuclear = 1 WHERE agreement_status = 4',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 2. 厂内见证计划
SET @has_iwp_is_nuclear := (SELECT COUNT(*) FROM information_schema.columns
  WHERE table_schema = DATABASE() AND table_name = 'sf_internal_witness_plan' AND column_name = 'is_nuclear');
SET @sql := IF(@has_iwp_is_nuclear = 0,
  'ALTER TABLE sf_internal_witness_plan ADD COLUMN is_nuclear tinyint unsigned NOT NULL DEFAULT 0 COMMENT ''是否核电（0否 1是）'' AFTER is_ab',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql := IF(@has_iwp_is_nuclear = 0,
  'UPDATE sf_internal_witness_plan p
   SET p.is_nuclear = 1
   WHERE p.source_type = 0
      OR EXISTS (SELECT 1 FROM sf_supervision_agreement a
                 WHERE a.del_flag = ''0''
                   AND a.factory_job_no_capacity = p.job_no
                   AND a.is_nuclear = 1)',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 3. 验证：两表新列存在，且回填数量与口径一致。
SELECT 'sf_supervision_agreement' AS table_name, is_nuclear, COUNT(*) AS row_count
FROM sf_supervision_agreement GROUP BY is_nuclear
UNION ALL
SELECT 'sf_internal_witness_plan', is_nuclear, COUNT(*)
FROM sf_internal_witness_plan GROUP BY is_nuclear;
