-- 厂内见证计划状态生命周期回滚。
-- 回滚边界：执行中无法恢复旧语义，统一回退为待执行；执行完毕回退为旧已完成，已取消回退为旧已撤回。
UPDATE sf_internal_witness_plan
SET plan_status = 3,
    update_time = COALESCE(update_time, SYSDATE())
WHERE plan_status = 4;

UPDATE sf_internal_witness_plan
SET plan_status = 4,
    update_time = COALESCE(update_time, SYSDATE())
WHERE plan_status = 5;

UPDATE sf_internal_witness_plan
SET plan_status = 5,
    update_time = COALESCE(update_time, SYSDATE())
WHERE plan_status = 6;

ALTER TABLE sf_internal_witness_plan
  MODIFY COLUMN plan_status tinyint unsigned NOT NULL DEFAULT 0 COMMENT '计划状态（0待下达 1已下达待确认 2待发通知单 3待执行 4已完成 5已撤回）';
