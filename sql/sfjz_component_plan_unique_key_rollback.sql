-- ------------------------------------------------------------
-- 部套件计划明细判重口径回滚 SQL（MySQL 8.0）
-- 旧口径：plan_id + 工号 + 部件 + 工序 + 工区
-- 注意：回滚会物理删除参考图号列及其数据；执行前必须完成备份。
-- ------------------------------------------------------------

-- 必须无结果；新口径可能允许旧口径重复，如有结果则旧唯一索引无法恢复。
SELECT
  plan_id,
  job_no,
  component_name,
  process_name,
  work_area,
  COUNT(*) AS duplicate_count
FROM `sf_component_plan_detail`
GROUP BY plan_id, job_no, component_name, process_name, work_area
HAVING COUNT(*) > 1;

-- 执行前应看到新索引：plan_id,job_no,ref_drawing_no,component_name,process_name,start_date。
SELECT
  index_name,
  non_unique,
  GROUP_CONCAT(column_name ORDER BY seq_in_index) AS index_columns
FROM information_schema.statistics
WHERE table_schema = DATABASE()
  AND table_name = 'sf_component_plan_detail'
  AND index_name = 'uk_sf_cpd_unique'
GROUP BY index_name, non_unique;

ALTER TABLE `sf_component_plan_detail`
  DROP INDEX `uk_sf_cpd_unique`,
  ADD UNIQUE KEY `uk_sf_cpd_unique` (`plan_id`, `job_no`, `component_name`, `process_name`, `work_area`) USING BTREE,
  DROP COLUMN `ref_drawing_no`;

-- 验证结果：应恢复旧五列唯一索引，且不再存在 ref_drawing_no 列。
SELECT
  index_name,
  non_unique,
  GROUP_CONCAT(column_name ORDER BY seq_in_index) AS index_columns
FROM information_schema.statistics
WHERE table_schema = DATABASE()
  AND table_name = 'sf_component_plan_detail'
  AND index_name = 'uk_sf_cpd_unique'
GROUP BY index_name, non_unique;

SELECT column_name
FROM information_schema.columns
WHERE table_schema = DATABASE()
  AND table_name = 'sf_component_plan_detail'
  AND column_name = 'ref_drawing_no';
