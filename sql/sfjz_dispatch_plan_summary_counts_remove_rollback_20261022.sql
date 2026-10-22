-- ------------------------------------------------------------
-- 生产调度计划四个汇总数量字段回滚（MySQL 8.0）
-- 注意：本脚本只能恢复字段结构和默认值，不能恢复升级时已删除的历史统计值。
-- 如需恢复历史值，必须使用升级前数据库备份按 plan_id 回填。
-- ------------------------------------------------------------

DROP PROCEDURE IF EXISTS `rollback_remove_dispatch_plan_summary_counts`;
DELIMITER $$
CREATE PROCEDURE `rollback_remove_dispatch_plan_summary_counts`()
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND table_name = 'sf_dispatch_plan'
          AND column_name = 'action_item_count'
    ) THEN
        ALTER TABLE `sf_dispatch_plan`
          ADD COLUMN `action_item_count` int NOT NULL DEFAULT 0 COMMENT '行动项数量'
          AFTER `manufacturing_plan_count`;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND table_name = 'sf_dispatch_plan'
          AND column_name = 'external_service_count'
    ) THEN
        ALTER TABLE `sf_dispatch_plan`
          ADD COLUMN `external_service_count` int NOT NULL DEFAULT 0 COMMENT '外部服务数量'
          AFTER `action_item_count`;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND table_name = 'sf_dispatch_plan'
          AND column_name = 'equipment_repair_count'
    ) THEN
        ALTER TABLE `sf_dispatch_plan`
          ADD COLUMN `equipment_repair_count` int NOT NULL DEFAULT 0 COMMENT '设备修理数量'
          AFTER `external_service_count`;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND table_name = 'sf_dispatch_plan'
          AND column_name = 'staff_capability_count'
    ) THEN
        ALTER TABLE `sf_dispatch_plan`
          ADD COLUMN `staff_capability_count` int NOT NULL DEFAULT 0 COMMENT '人员能力数量'
          AFTER `equipment_repair_count`;
    END IF;
END$$
DELIMITER ;

CALL `rollback_remove_dispatch_plan_summary_counts`();
DROP PROCEDURE IF EXISTS `rollback_remove_dispatch_plan_summary_counts`;

-- 验证：应返回 4 行，且字段均为 NOT NULL、默认值 0。
SELECT column_name, column_type, is_nullable, column_default
FROM information_schema.columns
WHERE table_schema = DATABASE()
  AND table_name = 'sf_dispatch_plan'
  AND column_name IN (
    'action_item_count',
    'external_service_count',
    'equipment_repair_count',
    'staff_capability_count'
  )
ORDER BY ordinal_position;
