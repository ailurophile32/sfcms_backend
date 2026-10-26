-- 厂内见证计划容量值持久化升级。
-- 适用：MySQL 8.0；可重复执行。

SET @sf_iwp_capacity_column_exists := (
    SELECT COUNT(*)
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND table_name = 'sf_internal_witness_plan'
      AND column_name = 'capacity_mw'
);
SET @sf_iwp_capacity_sql := IF(
    @sf_iwp_capacity_column_exists = 0,
    'ALTER TABLE `sf_internal_witness_plan` ADD COLUMN `capacity_mw` int unsigned DEFAULT NULL COMMENT ''容量值（MW），由工号规则生成'' AFTER `job_no`',
    'SELECT ''skip capacity_mw: column exists'' AS message'
);
PREPARE sf_iwp_capacity_stmt FROM @sf_iwp_capacity_sql;
EXECUTE sf_iwp_capacity_stmt;
DEALLOCATE PREPARE sf_iwp_capacity_stmt;

DROP TEMPORARY TABLE IF EXISTS tmp_sfjz_iwp_capacity;
CREATE TEMPORARY TABLE tmp_sfjz_iwp_capacity (
    plan_id bigint NOT NULL PRIMARY KEY,
    normalized_job_no varchar(100) NOT NULL,
    standard_job_no varchar(100) NOT NULL
) ENGINE=InnoDB;

INSERT INTO tmp_sfjz_iwp_capacity (plan_id, normalized_job_no, standard_job_no)
SELECT normalized.plan_id,
       normalized.normalized_job_no,
       CASE
           WHEN normalized.normalized_job_no LIKE 'Z-1307%'
               THEN TRIM(SUBSTRING(normalized.normalized_job_no, 7))
           ELSE normalized.normalized_job_no
       END
FROM (
    SELECT plan_id, UPPER(TRIM(job_no)) AS normalized_job_no
    FROM sf_internal_witness_plan
) normalized;

-- 标准工号优先；只有标准格式不匹配时才接受末尾显式“数字+MW”的历史文本。
UPDATE sf_internal_witness_plan plan
INNER JOIN tmp_sfjz_iwp_capacity parsed ON parsed.plan_id = plan.plan_id
SET plan.capacity_mw = CASE
    WHEN parsed.standard_job_no REGEXP '^([AB][BNS]|NE|NF)[0-9]{3}[A-Z][0-9]{2}[A-Z][0-9]{3}$'
        THEN NULLIF(CAST(SUBSTRING(parsed.standard_job_no, 3, 3) AS UNSIGNED), 0)
    WHEN parsed.standard_job_no REGEXP '^[ABCDEFX][0-9]{4}[A-Z][0-9]{2}[A-Z][0-9]{3}$'
        THEN NULLIF(CAST(SUBSTRING(parsed.standard_job_no, 2, 4) AS UNSIGNED), 0)
    WHEN parsed.standard_job_no REGEXP '^[YJZ][0-9]{4}[0-9]{7}$'
        THEN NULLIF(CAST(SUBSTRING(parsed.standard_job_no, 2, 4) AS UNSIGNED), 0)
    WHEN parsed.normalized_job_no REGEXP '^(.*[[:space:]])?[0-9]{1,4}[[:space:]]*MW[[:space:]]*$'
        THEN NULLIF(CAST(REGEXP_SUBSTR(
            REGEXP_SUBSTR(parsed.normalized_job_no, '[0-9]{1,4}[[:space:]]*MW[[:space:]]*$'),
            '[0-9]{1,4}'
        ) AS UNSIGNED), 0)
    ELSE NULL
END;

DROP TEMPORARY TABLE tmp_sfjz_iwp_capacity;

SET @sf_iwp_capacity_index_exists := (
    SELECT COUNT(*)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'sf_internal_witness_plan'
      AND index_name = 'idx_sf_iwp_capacity'
);
SET @sf_iwp_capacity_sql := IF(
    @sf_iwp_capacity_index_exists = 0,
    'ALTER TABLE `sf_internal_witness_plan` ADD INDEX `idx_sf_iwp_capacity` (`del_flag`, `capacity_mw`, `plan_id`)',
    'SELECT ''skip idx_sf_iwp_capacity: index exists'' AS message'
);
PREPARE sf_iwp_capacity_stmt FROM @sf_iwp_capacity_sql;
EXECUTE sf_iwp_capacity_stmt;
DEALLOCATE PREPARE sf_iwp_capacity_stmt;

SELECT COUNT(*) AS total_rows,
       SUM(capacity_mw IS NOT NULL) AS classified_rows,
       SUM(capacity_mw IS NULL) AS unclassified_rows
FROM sf_internal_witness_plan;
