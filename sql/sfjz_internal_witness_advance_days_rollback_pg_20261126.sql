-- PostgreSQL：回退「厂内见证计划 · 提前通知日期提醒」的统一提前通知天数配置。
-- 回退范围：将 sys_notification_rule.WITNESS_ADVANCE_INTERNAL 的 advance_days 恢复为 NULL 并登记一次存量校准任务。
-- 注意事项：
--   1. 若升级后管理员已将 advance_days 改为非 0 值，本脚本会将其清回 NULL；如需保留记录请先备份该行。
--   2. 已发出的历史邮件与历史站内通知属于审计记录，不会物理删除；需配合回退前后端代码使用。

BEGIN;

UPDATE sys_notification_rule
SET advance_days = NULL,
    remark = '按提前通知日期当天通知时间发送',
    update_by = 'rollback_20261126',
    update_time = (date_trunc('second', statement_timestamp())::timestamp)
WHERE rule_code = 'WITNESS_ADVANCE_INTERNAL';

-- 若当前没有排队或执行中的存量校准任务，补建一条校准任务以按原提前通知日期重算开放提醒。
INSERT INTO sys_notification_sync_job
    (job_type, rule_version, job_status, total_count, processed_count, retry_count,
     create_by, create_time, update_by, update_time)
SELECT 'RULE_RECONCILE',
       COALESCE(MAX(version), 0),
       0,
       0,
       0,
       0,
       'rollback_20261126',
       (date_trunc('second', statement_timestamp())::timestamp),
       'rollback_20261126',
       (date_trunc('second', statement_timestamp())::timestamp)
FROM sys_notification_rule
WHERE NOT EXISTS (
    SELECT 1
    FROM sys_notification_sync_job
    WHERE job_type = 'RULE_RECONCILE'
      AND job_status IN (0, 1)
);

COMMIT;

-- 核验：advance_days 应恢复为 NULL，且存在最新校准任务。
SELECT current_database() AS database_name,
       rule_code,
       rule_name,
       enabled_flag,
       advance_days,
       to_char(date '2000-01-01' + send_time, 'HH24:MI') AS send_time,
       version,
       remark
FROM sys_notification_rule
WHERE rule_code = 'WITNESS_ADVANCE_INTERNAL';

SELECT sync_job_id, job_type, rule_version, job_status, create_by, create_time
FROM sys_notification_sync_job
ORDER BY sync_job_id DESC
LIMIT 3;
