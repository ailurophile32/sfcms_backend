-- PostgreSQL：为「厂内见证计划 · 提前通知日期提醒」初始化统一提前通知天数默认值（0 天）。
-- 执行范围：分别连接已确认的目标库执行；本脚本只更新 sys_notification_rule.WITNESS_ADVANCE_INTERNAL 一行数据，不修改表结构。
-- 幂等性：仅在 advance_days IS NULL 时补填 0，保留管理员已手动保存的非空配置；重复执行安全。
-- 兼容性：后端查询与触发 SQL 已对 NULL 兜底按 0 处理，可先部署代码或先执行脚本，均不改变存量提醒日期。

BEGIN;

UPDATE sys_notification_rule
SET advance_days = 0,
    remark = '按提前通知日期减统一提前通知天数后的通知时间发送',
    update_by = 'migration_20261126',
    update_time = (date_trunc('second', statement_timestamp())::timestamp)
WHERE rule_code = 'WITNESS_ADVANCE_INTERNAL'
  AND advance_days IS NULL;

COMMIT;

-- 核验：WITNESS_ADVANCE_INTERNAL 规则存在且 advance_days 非空（未手工修改时为 0）。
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
