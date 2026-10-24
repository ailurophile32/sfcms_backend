-- 厂内见证计划状态生命周期升级。
-- 只有字段注释仍明确使用旧编码时才迁移；新编码库重复执行不会再次平移 4/5。
SET @legacy_internal_plan_status := (
  SELECT COUNT(*)
  FROM information_schema.columns
  WHERE table_schema = DATABASE()
    AND table_name = 'sf_internal_witness_plan'
    AND column_name = 'plan_status'
    AND column_comment LIKE '%4已完成%'
    AND column_comment LIKE '%5已撤回%'
);

SET @migrate_internal_plan_status_sql := IF(
  @legacy_internal_plan_status = 1,
  'UPDATE sf_internal_witness_plan SET plan_status = CASE plan_status WHEN 4 THEN 5 WHEN 5 THEN 6 ELSE plan_status END, update_time = COALESCE(update_time, SYSDATE()) WHERE plan_status IN (4, 5)',
  'SELECT 1'
);
PREPARE migrate_internal_plan_status_stmt FROM @migrate_internal_plan_status_sql;
EXECUTE migrate_internal_plan_status_stmt;
DEALLOCATE PREPARE migrate_internal_plan_status_stmt;

ALTER TABLE sf_internal_witness_plan
  MODIFY COLUMN plan_status tinyint unsigned NOT NULL DEFAULT 0 COMMENT '计划状态（0待下达 1历史确认节点〔仅旧实例〕 2待发通知单 3待执行 4执行中 5见证通知已完成 6历史已取消〔兼容隐藏〕 7手工关闭）';

SELECT @legacy_internal_plan_status AS migrated_legacy_status_encoding;
