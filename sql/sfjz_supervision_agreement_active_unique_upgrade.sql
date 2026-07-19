-- 监造协议台账有效记录唯一约束升级 SQL（MySQL 8.0）。
-- 适用范围：仅用于仍保留旧索引 uk_sf_sa_job_no_capacity，且尚无 active_unique_flag 的环境。
-- 注意：sfjzcms_dev 已完成该迁移，不得重复执行。
-- 本脚本与 sfjz_supervision_agreement_hardcode_upgrade.sql 中的唯一索引变更二选一执行。

-- 必须无结果；如有结果，先处理重复的有效记录再执行 DDL。
SELECT factory_job_no_capacity, project_name, COUNT(*) AS duplicate_count
FROM sf_supervision_agreement
WHERE del_flag = '0'
GROUP BY factory_job_no_capacity, project_name
HAVING COUNT(*) > 1;

-- 执行前应只看到旧索引 uk_sf_sa_job_no_capacity。
SELECT
  index_name,
  non_unique,
  GROUP_CONCAT(column_name ORDER BY seq_in_index) AS index_columns
FROM information_schema.statistics
WHERE table_schema = DATABASE()
  AND table_name = 'sf_supervision_agreement'
  AND index_name IN ('uk_sf_sa_job_no_capacity', 'uk_sf_sa_active_job_project')
GROUP BY index_name, non_unique;

-- 执行前必须无结果。
SELECT column_name, column_type, extra, generation_expression
FROM information_schema.columns
WHERE table_schema = DATABASE()
  AND table_name = 'sf_supervision_agreement'
  AND column_name = 'active_unique_flag';

ALTER TABLE sf_supervision_agreement
  ADD COLUMN active_unique_flag tinyint
    GENERATED ALWAYS AS (CASE WHEN del_flag = '0' THEN 1 ELSE NULL END) STORED
    COMMENT '有效记录唯一约束标记',
  ADD UNIQUE INDEX uk_sf_sa_active_job_project (
    factory_job_no_capacity,
    project_name,
    active_unique_flag
  ) COMMENT '有效台账联合唯一识别口径',
  DROP INDEX uk_sf_sa_job_no_capacity;

-- 验证结果：应只有三列唯一索引，生成列应为 STORED GENERATED。
SELECT
  s.index_name,
  s.non_unique,
  GROUP_CONCAT(s.column_name ORDER BY s.seq_in_index) AS index_columns
FROM information_schema.statistics s
WHERE s.table_schema = DATABASE()
  AND s.table_name = 'sf_supervision_agreement'
  AND s.index_name = 'uk_sf_sa_active_job_project'
GROUP BY s.index_name, s.non_unique;

SELECT column_name, column_type, extra, generation_expression
FROM information_schema.columns
WHERE table_schema = DATABASE()
  AND table_name = 'sf_supervision_agreement'
  AND column_name = 'active_unique_flag';
