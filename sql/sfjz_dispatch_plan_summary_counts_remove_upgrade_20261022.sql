-- ------------------------------------------------------------
-- 生产调度计划删除四个汇总数量字段（MySQL 8.0）
-- 注意：DROP COLUMN 会永久删除历史统计值，执行前必须完成数据库备份。
-- ------------------------------------------------------------

-- 执行前核对待删除字段及非零数据量。
SELECT column_name, column_type, is_nullable, column_default
FROM information_schema.columns
WHERE table_schema = DATABASE()
  AND table_name = 'sf_dispatch_plan'
  AND column_name IN (
    'action_item_count',
    'external_service_count',
    'equipment_repair_count',
    'staff_capability_count'
  );

SET @dispatch_summary_count_check_sql := IF(
  (
    SELECT COUNT(*)
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND table_name = 'sf_dispatch_plan'
      AND column_name IN (
        'action_item_count',
        'external_service_count',
        'equipment_repair_count',
        'staff_capability_count'
      )
  ) = 4,
  'SELECT COUNT(*) AS plans_with_summary_count_data FROM `sf_dispatch_plan` WHERE `action_item_count` <> 0 OR `external_service_count` <> 0 OR `equipment_repair_count` <> 0 OR `staff_capability_count` <> 0',
  'SELECT ''summary count columns are incomplete or already removed'' AS migration_status'
);
PREPARE dispatch_summary_count_check_stmt FROM @dispatch_summary_count_check_sql;
EXECUTE dispatch_summary_count_check_stmt;
DEALLOCATE PREPARE dispatch_summary_count_check_stmt;

-- 清理管理员默认和用户个人偏好中的失效字段键。
DELETE FROM `sys_table_column_default`
WHERE `table_name` = 'plan-production-schedule'
  AND `column_key` IN (
    'actionItemCount',
    'externalServiceCount',
    'equipmentRepairCount',
    'staffCapabilityCount'
  );

DELETE FROM `sys_user_table_column_preference`
WHERE `table_name` = 'plan-production-schedule'
  AND `column_key` IN (
    'actionItemCount',
    'externalServiceCount',
    'equipmentRepairCount',
    'staffCapabilityCount'
  );

DROP PROCEDURE IF EXISTS `upgrade_remove_dispatch_plan_summary_counts`;
DELIMITER $$
CREATE PROCEDURE `upgrade_remove_dispatch_plan_summary_counts`()
BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND table_name = 'sf_dispatch_plan'
          AND column_name = 'action_item_count'
    ) THEN
        ALTER TABLE `sf_dispatch_plan` DROP COLUMN `action_item_count`;
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND table_name = 'sf_dispatch_plan'
          AND column_name = 'external_service_count'
    ) THEN
        ALTER TABLE `sf_dispatch_plan` DROP COLUMN `external_service_count`;
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND table_name = 'sf_dispatch_plan'
          AND column_name = 'equipment_repair_count'
    ) THEN
        ALTER TABLE `sf_dispatch_plan` DROP COLUMN `equipment_repair_count`;
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND table_name = 'sf_dispatch_plan'
          AND column_name = 'staff_capability_count'
    ) THEN
        ALTER TABLE `sf_dispatch_plan` DROP COLUMN `staff_capability_count`;
    END IF;
END$$
DELIMITER ;

CALL `upgrade_remove_dispatch_plan_summary_counts`();
DROP PROCEDURE IF EXISTS `upgrade_remove_dispatch_plan_summary_counts`;

-- 验证：以下查询均应返回 0 行。
SELECT column_name
FROM information_schema.columns
WHERE table_schema = DATABASE()
  AND table_name = 'sf_dispatch_plan'
  AND column_name IN (
    'action_item_count',
    'external_service_count',
    'equipment_repair_count',
    'staff_capability_count'
  );

SELECT `table_name`, `column_key`
FROM `sys_table_column_default`
WHERE `table_name` = 'plan-production-schedule'
  AND `column_key` IN (
    'actionItemCount',
    'externalServiceCount',
    'equipmentRepairCount',
    'staffCapabilityCount'
  );

SELECT `table_name`, `column_key`
FROM `sys_user_table_column_preference`
WHERE `table_name` = 'plan-production-schedule'
  AND `column_key` IN (
    'actionItemCount',
    'externalServiceCount',
    'equipmentRepairCount',
    'staffCapabilityCount'
  );
