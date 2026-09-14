-- 生产调度计划编辑能力升级。
-- 说明：会议日期由导入时间回填；见证计划状态改为数值枚举，仍仅作为 M-03 手工标记。
-- sf_dispatch_plan_detail.witness_plan_status：0=未创建，1=已创建。
-- 执行前必须确认以下预检查均返回 0，避免非预期数据被强制转换。
SELECT COUNT(*) AS missing_create_time
FROM sf_dispatch_plan
WHERE create_time IS NULL;

SELECT COUNT(*) AS invalid_witness_plan_status
FROM sf_dispatch_plan_detail
WHERE witness_plan_status IS NULL
   OR TRIM(CAST(witness_plan_status AS CHAR)) NOT IN ('0', '1');

ALTER TABLE sf_dispatch_plan
    ADD COLUMN meeting_date DATE NULL COMMENT '会议日期，默认取导入日期' AFTER meeting_title;

UPDATE sf_dispatch_plan
SET meeting_date = DATE(create_time)
WHERE meeting_date IS NULL;

ALTER TABLE sf_dispatch_plan
    MODIFY COLUMN meeting_date DATE NOT NULL COMMENT '会议日期，默认取导入日期';

ALTER TABLE sf_dispatch_plan_detail
    MODIFY COLUMN witness_plan_status TINYINT UNSIGNED NOT NULL DEFAULT 0
        COMMENT '厂内见证计划状态（0-，1-已创建）';
