-- 厂内见证计划满意度提醒与工作联系单精确关联升级。
-- 可重复执行；本脚本只升级结构和规则，不按业务状态删除任何计划。

SET @add_internal_plan_column_sql := IF(
  EXISTS (SELECT 1 FROM information_schema.columns
          WHERE table_schema = DATABASE() AND table_name = 'sf_work_contact'
            AND column_name = 'internal_plan_id'),
  'SELECT 1',
  'ALTER TABLE sf_work_contact ADD COLUMN internal_plan_id BIGINT NULL COMMENT ''关联厂内见证计划ID'' AFTER project_name'
);
PREPARE add_internal_plan_column_stmt FROM @add_internal_plan_column_sql;
EXECUTE add_internal_plan_column_stmt;
DEALLOCATE PREPARE add_internal_plan_column_stmt;

SET @add_internal_plan_index_sql := IF(
  EXISTS (SELECT 1 FROM information_schema.statistics
          WHERE table_schema = DATABASE() AND table_name = 'sf_work_contact'
            AND index_name = 'idx_sf_work_contact_internal_plan'),
  'SELECT 1',
  'ALTER TABLE sf_work_contact ADD INDEX idx_sf_work_contact_internal_plan (internal_plan_id, del_flag, contact_id)'
);
PREPARE add_internal_plan_index_stmt FROM @add_internal_plan_index_sql;
EXECUTE add_internal_plan_index_stmt;
DEALLOCATE PREPARE add_internal_plan_index_stmt;

INSERT IGNORE INTO sys_notification_rule
  (rule_code, rule_name, rule_type, enabled_flag, advance_days, send_time,
   nuclear_days, conventional_days, remark)
VALUES
  ('IWP_SATISFACTION_SURVEY', '客户满意度调查提醒', 1, 1, NULL, NULL,
   NULL, NULL, '同工号全部厂内见证点手工关闭后通知当前监造协议负责人');

UPDATE sys_notification_rule
SET remark = '同工号全部厂内见证点手工关闭后通知当前监造协议负责人'
WHERE rule_code = 'IWP_SATISFACTION_SURVEY';

SELECT DATABASE() AS current_database;
SHOW COLUMNS FROM sf_work_contact LIKE 'internal_plan_id';
SHOW INDEX FROM sf_work_contact WHERE Key_name = 'idx_sf_work_contact_internal_plan';
SELECT COUNT(*) AS cancelled_plan_count FROM sf_internal_witness_plan WHERE plan_status = 6;
