-- 仅删除本功能新增规则；已发邀请冻结的 due_time 保持不变。
START TRANSACTION;

DELETE FROM sys_notification_rule
WHERE rule_code IN ('RCA_ANALYSIS_FILL_TIMEOUT', 'RCA_MEASURE_FILL_TIMEOUT');

COMMIT;

SELECT COUNT(*) AS remaining_rule_count
FROM sys_notification_rule
WHERE rule_code IN ('RCA_ANALYSIS_FILL_TIMEOUT', 'RCA_MEASURE_FILL_TIMEOUT');
