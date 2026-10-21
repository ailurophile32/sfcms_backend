-- 厂内见证计划状态生命周期升级。
-- 执行顺序：先迁移历史编码，再更新字段注释；4 已完成迁移为 5 执行完毕，5 已撤回迁移为 6 已取消。
UPDATE sf_internal_witness_plan
SET plan_status = 6,
    update_time = COALESCE(update_time, SYSDATE())
WHERE plan_status = 5;

UPDATE sf_internal_witness_plan
SET plan_status = 5,
    update_time = COALESCE(update_time, SYSDATE())
WHERE plan_status = 4;

ALTER TABLE sf_internal_witness_plan
  MODIFY COLUMN plan_status tinyint unsigned NOT NULL DEFAULT 0 COMMENT '计划状态（0待下达 1已下达待确认〔仅旧实例〕 2待发通知单 3待执行 4执行中 5执行完毕 6已取消）';
