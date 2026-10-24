-- 回滚工作联系单精确关联字段；升级脚本不再删除任何计划数据。

SET @drop_internal_plan_index_sql := IF(
  EXISTS (SELECT 1 FROM information_schema.statistics
          WHERE table_schema = DATABASE() AND table_name = 'sf_work_contact'
            AND index_name = 'idx_sf_work_contact_internal_plan'),
  'ALTER TABLE sf_work_contact DROP INDEX idx_sf_work_contact_internal_plan',
  'SELECT 1'
);
PREPARE drop_internal_plan_index_stmt FROM @drop_internal_plan_index_sql;
EXECUTE drop_internal_plan_index_stmt;
DEALLOCATE PREPARE drop_internal_plan_index_stmt;

SET @drop_internal_plan_column_sql := IF(
  EXISTS (SELECT 1 FROM information_schema.columns
          WHERE table_schema = DATABASE() AND table_name = 'sf_work_contact'
            AND column_name = 'internal_plan_id'),
  'ALTER TABLE sf_work_contact DROP COLUMN internal_plan_id',
  'SELECT 1'
);
PREPARE drop_internal_plan_column_stmt FROM @drop_internal_plan_column_sql;
EXECUTE drop_internal_plan_column_stmt;
DEALLOCATE PREPARE drop_internal_plan_column_stmt;

DELETE FROM sys_notification_rule
WHERE rule_code = 'IWP_SATISFACTION_SURVEY'
  AND NOT EXISTS (
    SELECT 1 FROM sys_business_notification
    WHERE rule_code = 'IWP_SATISFACTION_SURVEY'
  );

SELECT DATABASE() AS current_database;
SELECT COUNT(*) AS internal_plan_column_count
FROM information_schema.columns
WHERE table_schema = DATABASE() AND table_name = 'sf_work_contact'
  AND column_name = 'internal_plan_id';
