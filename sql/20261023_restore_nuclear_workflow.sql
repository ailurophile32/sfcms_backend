-- 经审批执行：仅恢复开发库 config_id=105 的配置，复用既有有效发布快照 125。
-- 不新增发布版本、不修改业务单据及实例、不改变角色或用户权限。
-- 回滚：20261023_restore_nuclear_workflow.rollback.sql。
START TRANSACTION;
UPDATE sys_workflow_config c
JOIN sys_workflow_config_snapshot s ON s.snapshot_id = 125 AND s.config_id = c.config_id
SET c.config_json = s.config_snapshot,
    c.version = s.version,
    c.config_fingerprint = s.config_fingerprint,
    c.update_by = 'codex-workflow-recovery',
    c.update_time = NOW()
WHERE c.config_id = 105 AND c.form_key = 0 AND c.del_flag = '0' AND c.status = '0'
  AND c.config_fingerprint = 'v1.4:nuclear-quality-plan-submit-buttons'
  AND c.update_time = '2026-10-22 21:03:00'
  AND s.del_flag = '0'
  AND s.config_fingerprint = 'v1.51:ac575a296fced64994c0df2a0ee898b5df03d08d588adf282bbe9dd9e9d6fbb6';
SELECT ROW_COUNT() AS restored_rows;
COMMIT;
