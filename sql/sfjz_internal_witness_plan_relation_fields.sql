-- 厂内见证计划关联字段改造。
-- 执行前先看检查结果；*_too_long 大于 0 时先清洗数据，本脚本会跳过对应缩长 ALTER，避免静默截断。

SELECT 'sf_internal_witness_plan.component_name' AS column_name, COUNT(*) AS too_long
FROM sf_internal_witness_plan
WHERE char_length(component_name) > 100
UNION ALL
SELECT 'sf_witness_point_template.witness_point', COUNT(*)
FROM sf_witness_point_template
WHERE char_length(witness_point) > 100
UNION ALL
SELECT 'sf_witness_point_template.plan_process', COUNT(*)
FROM sf_witness_point_template
WHERE char_length(plan_process) > 100
UNION ALL
SELECT 'sf_component_plan_detail.component_name', COUNT(*)
FROM sf_component_plan_detail
WHERE char_length(component_name) > 100
UNION ALL
SELECT 'sf_component_plan_detail.process_name', COUNT(*)
FROM sf_component_plan_detail
WHERE char_length(process_name) > 100
UNION ALL
SELECT 'sf_dispatch_plan_detail.process_name', COUNT(*)
FROM sf_dispatch_plan_detail
WHERE char_length(process_name) > 100;

SET @iwp_component_too_long := (SELECT COUNT(*) FROM sf_internal_witness_plan WHERE char_length(component_name) > 100);
SET @wpt_witness_too_long := (SELECT COUNT(*) FROM sf_witness_point_template WHERE char_length(witness_point) > 100);
SET @wpt_process_too_long := (SELECT COUNT(*) FROM sf_witness_point_template WHERE char_length(plan_process) > 100);
SET @cpd_component_too_long := (SELECT COUNT(*) FROM sf_component_plan_detail WHERE char_length(component_name) > 100);
SET @cpd_process_too_long := (SELECT COUNT(*) FROM sf_component_plan_detail WHERE char_length(process_name) > 100);
SET @dpd_process_too_long := (SELECT COUNT(*) FROM sf_dispatch_plan_detail WHERE char_length(process_name) > 100);

SET @iwp_plan_process_exists := (
  SELECT COUNT(*) FROM information_schema.columns
  WHERE table_schema = DATABASE() AND table_name = 'sf_internal_witness_plan' AND column_name = 'plan_process'
);
SET @iwp_witness_point_exists := (
  SELECT COUNT(*) FROM information_schema.columns
  WHERE table_schema = DATABASE() AND table_name = 'sf_internal_witness_plan' AND column_name = 'witness_point'
);
SET @iwp_process_name_exists := (
  SELECT COUNT(*) FROM information_schema.columns
  WHERE table_schema = DATABASE() AND table_name = 'sf_internal_witness_plan' AND column_name = 'process_name'
);
SET @iwp_witness_point_code_exists := (
  SELECT COUNT(*) FROM information_schema.columns
  WHERE table_schema = DATABASE() AND table_name = 'sf_internal_witness_plan' AND column_name = 'witness_point_code'
);
SET @iwp_witness_point_name_exists := (
  SELECT COUNT(*) FROM information_schema.columns
  WHERE table_schema = DATABASE() AND table_name = 'sf_internal_witness_plan' AND column_name = 'witness_point_name'
);

SET @ddl := IF(@iwp_plan_process_exists = 0,
  'ALTER TABLE sf_internal_witness_plan ADD COLUMN plan_process varchar(100) NOT NULL DEFAULT '''' COMMENT ''作业计划工序字典值'' AFTER component_name',
  'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl := IF(@iwp_witness_point_exists = 0,
  'ALTER TABLE sf_internal_witness_plan ADD COLUMN witness_point varchar(100) NOT NULL DEFAULT '''' COMMENT ''见证点字典值'' AFTER plan_process',
  'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl := IF(@iwp_process_name_exists > 0,
  'UPDATE sf_internal_witness_plan SET plan_process = process_name WHERE length(plan_process) = 0 AND process_name IS NOT NULL AND length(process_name) > 0',
  'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 先把旧冗余列回填到新字典值列，再删除旧列，避免已录入计划丢失见证点。
SET @ddl := CASE
  WHEN @iwp_witness_point_code_exists > 0 AND @iwp_witness_point_name_exists > 0 THEN
    'UPDATE sf_internal_witness_plan SET witness_point = CASE WHEN witness_point_code IS NOT NULL AND length(witness_point_code) > 0 THEN witness_point_code ELSE COALESCE(witness_point_name, witness_point) END WHERE length(witness_point) = 0 AND (witness_point_code IS NOT NULL OR witness_point_name IS NOT NULL)'
  WHEN @iwp_witness_point_code_exists > 0 THEN
    'UPDATE sf_internal_witness_plan SET witness_point = witness_point_code WHERE length(witness_point) = 0 AND witness_point_code IS NOT NULL AND length(witness_point_code) > 0'
  WHEN @iwp_witness_point_name_exists > 0 THEN
    'UPDATE sf_internal_witness_plan SET witness_point = witness_point_name WHERE length(witness_point) = 0 AND witness_point_name IS NOT NULL AND length(witness_point_name) > 0'
  ELSE 'SELECT 1'
END;
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl := IF(@iwp_process_name_exists > 0,
  'ALTER TABLE sf_internal_witness_plan DROP COLUMN process_name',
  'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl := IF(@iwp_witness_point_code_exists > 0,
  'ALTER TABLE sf_internal_witness_plan DROP COLUMN witness_point_code',
  'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl := IF(@iwp_witness_point_name_exists > 0,
  'ALTER TABLE sf_internal_witness_plan DROP COLUMN witness_point_name',
  'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl := IF(@iwp_component_too_long = 0,
  'ALTER TABLE sf_internal_witness_plan MODIFY COLUMN component_name varchar(100) NOT NULL DEFAULT '''' COMMENT ''部件名称''',
  'SELECT ''skip sf_internal_witness_plan.component_name: too long data exists'' AS warning');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl := IF(@wpt_witness_too_long = 0,
  'ALTER TABLE sf_witness_point_template MODIFY COLUMN witness_point varchar(100) NOT NULL DEFAULT '''' COMMENT ''见证点''',
  'SELECT ''skip sf_witness_point_template.witness_point: too long data exists'' AS warning');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl := IF(@wpt_process_too_long = 0,
  'ALTER TABLE sf_witness_point_template MODIFY COLUMN plan_process varchar(100) NOT NULL DEFAULT '''' COMMENT ''作业计划工序''',
  'SELECT ''skip sf_witness_point_template.plan_process: too long data exists'' AS warning');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl := IF(@cpd_component_too_long = 0,
  'ALTER TABLE sf_component_plan_detail MODIFY COLUMN component_name varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '''' COMMENT ''名称''',
  'SELECT ''skip sf_component_plan_detail.component_name: too long data exists'' AS warning');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl := IF(@cpd_process_too_long = 0,
  'ALTER TABLE sf_component_plan_detail MODIFY COLUMN process_name varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '''' COMMENT ''工序''',
  'SELECT ''skip sf_component_plan_detail.process_name: too long data exists'' AS warning');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl := IF(@dpd_process_too_long = 0,
  'ALTER TABLE sf_dispatch_plan_detail MODIFY COLUMN process_name varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT ''工序''',
  'SELECT ''skip sf_dispatch_plan_detail.process_name: too long data exists'' AS warning');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @iwp_job_index_exists := (
  SELECT COUNT(*) FROM information_schema.statistics
  WHERE table_schema = DATABASE()
    AND table_name = 'sf_internal_witness_plan'
    AND index_name = 'idx_sf_iwp_job'
);
SET @ddl := IF(@iwp_job_index_exists = 0,
  'ALTER TABLE sf_internal_witness_plan ADD INDEX idx_sf_iwp_job (del_flag, job_no)',
  'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @iwp_relation_index_exists := (
  SELECT COUNT(*) FROM information_schema.statistics
  WHERE table_schema = DATABASE()
    AND table_name = 'sf_internal_witness_plan'
    AND index_name = 'idx_sf_iwp_template_relation'
);
SET @ddl := IF(@iwp_relation_index_exists = 0,
  'ALTER TABLE sf_internal_witness_plan ADD INDEX idx_sf_iwp_template_relation (del_flag, work_area, component_name, plan_process, witness_point)',
  'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @wpt_relation_index_exists := (
  SELECT COUNT(*) FROM information_schema.statistics
  WHERE table_schema = DATABASE()
    AND table_name = 'sf_witness_point_template'
    AND index_name = 'idx_sf_wpt_relation'
);
SET @ddl := IF(@wpt_relation_index_exists = 0,
  'ALTER TABLE sf_witness_point_template ADD INDEX idx_sf_wpt_relation (status, work_area, component_name, plan_process, witness_point)',
  'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
