-- 厂内见证计划容量值持久化回滚。
-- capacity_mw 是可由 job_no 重新生成的派生数据，回滚时直接删除索引和字段。

SET @sf_iwp_capacity_index_exists := (
    SELECT COUNT(*)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'sf_internal_witness_plan'
      AND index_name = 'idx_sf_iwp_capacity'
);
SET @sf_iwp_capacity_sql := IF(
    @sf_iwp_capacity_index_exists > 0,
    'ALTER TABLE `sf_internal_witness_plan` DROP INDEX `idx_sf_iwp_capacity`',
    'SELECT ''skip idx_sf_iwp_capacity: index missing'' AS message'
);
PREPARE sf_iwp_capacity_stmt FROM @sf_iwp_capacity_sql;
EXECUTE sf_iwp_capacity_stmt;
DEALLOCATE PREPARE sf_iwp_capacity_stmt;

SET @sf_iwp_capacity_column_exists := (
    SELECT COUNT(*)
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND table_name = 'sf_internal_witness_plan'
      AND column_name = 'capacity_mw'
);
SET @sf_iwp_capacity_sql := IF(
    @sf_iwp_capacity_column_exists > 0,
    'ALTER TABLE `sf_internal_witness_plan` DROP COLUMN `capacity_mw`',
    'SELECT ''skip capacity_mw: column missing'' AS message'
);
PREPARE sf_iwp_capacity_stmt FROM @sf_iwp_capacity_sql;
EXECUTE sf_iwp_capacity_stmt;
DEALLOCATE PREPARE sf_iwp_capacity_stmt;
