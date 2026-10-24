-- 回滚 sfjz_is_nuclear_flag_upgrade_20261022.sql：删除监造协议台账、厂内见证计划的 is_nuclear 列。
-- 注意：回滚会丢失用户在两张表上手工维护的“是否核电”值；回滚前需同时回退对应版本的前后端代码。脚本可重复执行。

SET @sql := IF((SELECT COUNT(*) FROM information_schema.columns
  WHERE table_schema = DATABASE() AND table_name = 'sf_internal_witness_plan' AND column_name = 'is_nuclear') > 0,
  'ALTER TABLE sf_internal_witness_plan DROP COLUMN is_nuclear',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql := IF((SELECT COUNT(*) FROM information_schema.columns
  WHERE table_schema = DATABASE() AND table_name = 'sf_supervision_agreement' AND column_name = 'is_nuclear') > 0,
  'ALTER TABLE sf_supervision_agreement DROP COLUMN is_nuclear',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;
