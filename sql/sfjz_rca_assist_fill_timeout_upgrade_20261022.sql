-- RCA 协填邀请填写时限。可重复执行；已有管理员配置不会被覆盖。
START TRANSACTION;

INSERT IGNORE INTO sys_notification_rule
  (rule_code, rule_name, rule_type, enabled_flag, advance_days, send_time,
   nuclear_days, conventional_days, remark, create_by, update_by)
VALUES
  ('RCA_ANALYSIS_FILL_TIMEOUT', 'RCA原因分析填写时限', 0, 1, 7, NULL,
   NULL, NULL, 'RCA原因分析协填邀请按自然日计算填写时限', 'upgrade', 'upgrade'),
  ('RCA_MEASURE_FILL_TIMEOUT', 'RCA纠正措施填写时限', 0, 1, 14, NULL,
   NULL, NULL, 'RCA纠正措施协填邀请按自然日计算填写时限', 'upgrade', 'upgrade');

COMMIT;

SELECT rule_code, rule_name, enabled_flag, advance_days, version
FROM sys_notification_rule
WHERE rule_code IN ('RCA_ANALYSIS_FILL_TIMEOUT', 'RCA_MEASURE_FILL_TIMEOUT')
ORDER BY rule_code;
