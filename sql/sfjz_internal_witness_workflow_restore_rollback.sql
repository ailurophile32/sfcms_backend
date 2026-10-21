-- 回滚厂内见证计划三节点流程配置。
-- 已启动实例仍按各自冻结快照运行；本脚本不回写任何业务记录状态。

DELETE FROM sys_workflow_config_snapshot
WHERE form_key = 5 AND version = 'v1.23'
  AND create_by = 'migration';

UPDATE sys_workflow_config c
INNER JOIN bak_iwp_flow_restore_20261021_config b ON b.config_id = c.config_id
SET c.flow_code = b.flow_code,
    c.flow_name = b.flow_name,
    c.form_type = b.form_type,
    c.form_key = b.form_key,
    c.version = b.version,
    c.manager_user_id = b.manager_user_id,
    c.manager_user_name = b.manager_user_name,
    c.status = b.status,
    c.config_json = b.config_json,
    c.config_fingerprint = b.config_fingerprint,
    c.del_flag = b.del_flag,
    c.update_by = 'migration-rollback',
    c.update_time = NOW(),
    c.remark = b.remark
WHERE c.form_key = 5 OR c.flow_code = 'WF_JZJH';

ALTER TABLE sf_internal_witness_plan
  MODIFY COLUMN plan_status tinyint unsigned NOT NULL DEFAULT 2
  COMMENT '计划状态（0待下达 1已下达待确认 2待发通知单 3待执行 4执行中 5执行完毕 6已取消）';

SELECT c.config_id, c.flow_code, c.flow_name, c.version,
       JSON_LENGTH(c.config_json, '$.nodes') AS node_count
FROM sys_workflow_config c
WHERE c.form_key = 5 OR c.flow_code = 'WF_JZJH';
