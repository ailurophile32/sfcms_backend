-- 生产调度计划编辑能力升级回滚脚本。
-- 说明：仅回滚本次新增字段和状态列类型；业务数据仍保留，删除策略继续使用软删除。
ALTER TABLE sf_dispatch_plan_detail
    MODIFY COLUMN witness_plan_status CHAR(1) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci
        NOT NULL DEFAULT '0' COMMENT '厂内见证计划状态（0未关联）';

ALTER TABLE sf_dispatch_plan
    DROP COLUMN meeting_date;
