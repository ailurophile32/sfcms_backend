-- ------------------------------------------------------------
-- 部套件计划明细判重口径升级 SQL（MySQL 8.0）
-- 新口径：plan_id + 工号 + 参考图号 + 部件 + 工序简述 + 开工日期
-- 说明：历史数据的参考图号无法自动推导，新增列统一回填为空字符串；参考图号选填，新导入和编辑未填写时同样保存为空字符串。
-- ------------------------------------------------------------

-- 执行前必须无结果；如已有同名字段，说明环境可能已执行过迁移，不得重复执行。
SELECT column_name, column_type, is_nullable, column_default
FROM information_schema.columns
WHERE table_schema = DATABASE()
  AND table_name = 'sf_component_plan_detail'
  AND column_name = 'ref_drawing_no';

ALTER TABLE `sf_component_plan_detail`
  ADD COLUMN `ref_drawing_no` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci
    NOT NULL DEFAULT '' COMMENT '参考图号' AFTER `job_no`;

-- 必须无结果；如有结果，停止执行后续索引变更，先由业务确认重复数据处置方式。
SELECT
  plan_id,
  job_no,
  ref_drawing_no,
  component_name,
  process_name,
  start_date,
  COUNT(*) AS duplicate_count
FROM `sf_component_plan_detail`
GROUP BY plan_id, job_no, ref_drawing_no, component_name, process_name, start_date
HAVING COUNT(*) > 1;

-- 执行前应只看到旧索引：plan_id,job_no,component_name,process_name,work_area。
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
  ADD UNIQUE KEY `uk_sf_cpd_unique` (
    `plan_id`,
    `job_no`,
    `ref_drawing_no`,
    `component_name`,
    `process_name`,
    `start_date`,
    `del_flag`
  ) USING BTREE;

-- 验证结果：应返回新六列唯一索引，参考图号列应为 varchar(100)、NOT NULL、默认空字符串。
SELECT
  index_name,
  non_unique,
  GROUP_CONCAT(column_name ORDER BY seq_in_index) AS index_columns
FROM information_schema.statistics
WHERE table_schema = DATABASE()
  AND table_name = 'sf_component_plan_detail'
  AND index_name = 'uk_sf_cpd_unique'
GROUP BY index_name, non_unique;

SELECT column_name, column_type, is_nullable, column_default
FROM information_schema.columns
WHERE table_schema = DATABASE()
  AND table_name = 'sf_component_plan_detail'
  AND column_name = 'ref_drawing_no';
