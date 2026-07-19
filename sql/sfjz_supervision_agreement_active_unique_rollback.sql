-- 监造协议台账有效记录唯一约束回滚 SQL（MySQL 8.0）。
-- 仅在需要恢复“厂内工号及容量全表唯一”的旧规则时执行。
-- 本脚本与 sfjz_supervision_agreement_hardcode_rollback.sql 中的唯一索引回滚二选一执行。

-- 必须无结果；旧索引不区分项目名称和软删除状态，任何重复工号都会阻止回滚。
SELECT factory_job_no_capacity, COUNT(*) AS duplicate_count
FROM sf_supervision_agreement
GROUP BY factory_job_no_capacity
HAVING COUNT(*) > 1;

-- 执行前应只看到新索引 uk_sf_sa_active_job_project。
SELECT
  index_name,
  non_unique,
  GROUP_CONCAT(column_name ORDER BY seq_in_index) AS index_columns
FROM information_schema.statistics
WHERE table_schema = DATABASE()
  AND table_name = 'sf_supervision_agreement'
  AND index_name IN ('uk_sf_sa_job_no_capacity', 'uk_sf_sa_active_job_project')
GROUP BY index_name, non_unique;

ALTER TABLE sf_supervision_agreement
  ADD UNIQUE INDEX uk_sf_sa_job_no_capacity (factory_job_no_capacity),
  DROP INDEX uk_sf_sa_active_job_project,
  DROP COLUMN active_unique_flag;

-- 验证结果：应只恢复单列唯一索引，且 active_unique_flag 不再存在。
SELECT
  s.index_name,
  s.non_unique,
  GROUP_CONCAT(s.column_name ORDER BY s.seq_in_index) AS index_columns
FROM information_schema.statistics s
WHERE s.table_schema = DATABASE()
  AND s.table_name = 'sf_supervision_agreement'
  AND s.index_name = 'uk_sf_sa_job_no_capacity'
GROUP BY s.index_name, s.non_unique;

SELECT column_name
FROM information_schema.columns
WHERE table_schema = DATABASE()
  AND table_name = 'sf_supervision_agreement'
  AND column_name = 'active_unique_flag';
