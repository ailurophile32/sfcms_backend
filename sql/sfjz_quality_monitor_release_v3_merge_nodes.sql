-- 质量监装放行 v3.0 八节点迁移（仅限 2026-10-21 已核对的 sfjzcms_dev 数据）。
-- 合并规则：项目经理任务归一为同轮取消，监造专员最终审批保留为已办；原始事实完整保存在备份表。

SET @qmr_v3_expected_database := 'sfjzcms_dev';
SELECT DATABASE() AS target_database, @qmr_v3_expected_database AS expected_database;

DROP TEMPORARY TABLE IF EXISTS qmr_v3_migration_guard;
CREATE TEMPORARY TABLE qmr_v3_migration_guard (
  ok tinyint NOT NULL,
  CONSTRAINT chk_qmr_v3_migration_guard CHECK (ok = 1)
);

-- 前置门禁：任何一条已核对事实发生变化，都在创建备份和修改数据之前中止。
INSERT INTO qmr_v3_migration_guard VALUES (DATABASE() = @qmr_v3_expected_database);
DELETE FROM qmr_v3_migration_guard;
INSERT INTO qmr_v3_migration_guard
SELECT COUNT(*) = 0
FROM information_schema.tables
WHERE table_schema = DATABASE()
  AND table_name IN (
    'bak_qmr_20261021_v3_config', 'bak_qmr_20261021_v3_snapshot',
    'bak_qmr_20261021_v3_release', 'bak_qmr_20261021_v3_instance',
    'bak_qmr_20261021_v3_task', 'bak_qmr_20261021_v3_log'
  );
DELETE FROM qmr_v3_migration_guard;
INSERT INTO qmr_v3_migration_guard
SELECT COUNT(*) = 1
   AND MIN(config_id) = 101
   AND MIN(version) = 'v2.0'
   AND MIN(status) = 0
   AND MIN(JSON_LENGTH(config_json, '$.nodes')) = 10
   AND MIN(JSON_UNQUOTE(JSON_EXTRACT(config_json, '$.nodes[3].nodeCode'))) = 'PROJECT_MANAGER_APPROVAL'
   AND MIN(JSON_UNQUOTE(JSON_EXTRACT(config_json, '$.nodes[4].nodeCode'))) = 'SUPERVISION_SPECIALIST_APPROVAL'
   AND MIN(JSON_UNQUOTE(JSON_EXTRACT(config_json, '$.nodes[7].nodeCode'))) = 'MONITOR_CONFIRMATION'
   AND MIN(JSON_UNQUOTE(JSON_EXTRACT(config_json, '$.nodes[8].nodeCode'))) = 'MONITOR_APPROVAL'
FROM sys_workflow_config
WHERE flow_code = 'WF_QMJZ' AND form_key = 2 AND del_flag = '0';
DELETE FROM qmr_v3_migration_guard;
INSERT INTO qmr_v3_migration_guard
SELECT COUNT(*) = 1
   AND MIN(config_id) = 101
   AND MIN(version) = 'v2.0'
   AND MIN(JSON_LENGTH(config_snapshot, '$.nodes')) = 10
   AND MIN(JSON_UNQUOTE(JSON_EXTRACT(config_snapshot, '$.nodes[3].nodeCode'))) = 'PROJECT_MANAGER_APPROVAL'
   AND MIN(JSON_UNQUOTE(JSON_EXTRACT(config_snapshot, '$.nodes[4].nodeCode'))) = 'SUPERVISION_SPECIALIST_APPROVAL'
   AND MIN(JSON_UNQUOTE(JSON_EXTRACT(config_snapshot, '$.nodes[7].nodeCode'))) = 'MONITOR_CONFIRMATION'
   AND MIN(JSON_UNQUOTE(JSON_EXTRACT(config_snapshot, '$.nodes[8].nodeCode'))) = 'MONITOR_APPROVAL'
FROM sys_workflow_config_snapshot
WHERE (flow_code = 'WF_QMJZ' OR form_key = 2) AND del_flag = '0';
DELETE FROM qmr_v3_migration_guard;
INSERT INTO qmr_v3_migration_guard
SELECT COUNT(*) = 2
   AND SUM(release_id IN (16, 17)) = 2
   AND SUM(release_no IN ('QMJZ-001', 'QMJZ-002')) = 2
   AND SUM(stage = 10) = 2
   AND SUM(release_id = 16 AND release_no = 'QMJZ-001' AND status = 2 AND enable_monitor = 0
       AND monitor_status = 0 AND workflow_instance_id = 146) = 1
   AND SUM(release_id = 17 AND release_no = 'QMJZ-002' AND status = 4 AND enable_monitor = 1
       AND monitor_status = 2 AND workflow_instance_id = 147) = 1
FROM sf_quality_monitor_release
WHERE del_flag = '0';
DELETE FROM qmr_v3_migration_guard;
INSERT INTO qmr_v3_migration_guard
SELECT COUNT(*) = 2
   AND SUM(instance_id IN (146, 147)) = 2
   AND SUM(config_id = 101 AND version = 'v2.0' AND current_node_index = 9
       AND current_node_code = 'COMPLETED' AND instance_status = 1 AND history_complete = 1) = 2
   AND SUM(instance_id = 146 AND business_id = 16 AND business_no = 'QMJZ-001' AND current_node_round = 6) = 1
   AND SUM(instance_id = 147 AND business_id = 17 AND business_no = 'QMJZ-002' AND current_node_round = 10) = 1
FROM sys_workflow_instance
WHERE form_key = 2 AND del_flag = '0';
DELETE FROM qmr_v3_migration_guard;
INSERT INTO qmr_v3_migration_guard
SELECT COUNT(*) = 12
   AND MIN(task_id) = 937 AND MAX(task_id) = 948
   AND SUM(record_type = 0 AND task_status = 1 AND sign_mode = 0) = 12
   AND SUM(task_id IN (941, 942, 947) AND assignee_user_id = 128) = 3
   AND SUM(task_id IN (943, 944, 948) AND assignee_user_id = 129) = 3
FROM sys_workflow_task
WHERE instance_id IN (146, 147) AND form_key = 2 AND del_flag = '0';
DELETE FROM qmr_v3_migration_guard;
INSERT INTO qmr_v3_migration_guard
SELECT COUNT(*) = 27
   AND MIN(log_id) = 1544 AND MAX(log_id) = 1570
   AND SUM(flow_version = 'v2.0') = 27
   AND SUM(log_id IN (1556, 1557, 1567) AND event_type = 1 AND result_type = 1) = 3
   AND SUM(log_id IN (1559, 1562, 1569) AND event_type = 1 AND result_type = 1
       AND operator_user_id = 129) = 3
FROM sys_workflow_log
WHERE instance_id IN (146, 147) AND form_key = 2 AND del_flag = '0';
DELETE FROM qmr_v3_migration_guard;
INSERT INTO qmr_v3_migration_guard
SELECT (SELECT COUNT(*) FROM sys_workflow_message
        WHERE form_key = 2 OR instance_id IN (146, 147)) = 0
   AND (SELECT COUNT(*) FROM sys_business_notification WHERE form_key = 2) = 0;

SET @qmr_v3_old_config := (SELECT config_json FROM sys_workflow_config WHERE config_id = 101);
SET @qmr_v3_old_snapshot := (SELECT config_snapshot FROM sys_workflow_config_snapshot WHERE snapshot_id = 129);
SET @qmr_v3_handler_ids := JSON_ARRAY(
  JSON_EXTRACT(@qmr_v3_old_config, '$.nodes[3].operatorConfigs.role.operatorUserIds[0]'),
  JSON_EXTRACT(@qmr_v3_old_config, '$.nodes[4].operatorConfigs.role.operatorUserIds[0]')
);

DELETE FROM qmr_v3_migration_guard;
INSERT INTO qmr_v3_migration_guard
SELECT JSON_LENGTH(@qmr_v3_handler_ids) = 2
   AND JSON_EXTRACT(@qmr_v3_handler_ids, '$[0]') = 128
   AND JSON_EXTRACT(@qmr_v3_handler_ids, '$[1]') = 129
   AND JSON_EXTRACT(@qmr_v3_old_snapshot, '$.nodes[3].assignees[0].userId') = 128
   AND JSON_EXTRACT(@qmr_v3_old_snapshot, '$.nodes[4].assignees[0].userId') = 129
   AND (SELECT COUNT(*) FROM sys_user WHERE user_id IN (128, 129)
        AND status = '0' AND del_flag = '0' AND active_flag = 'Y') = 2;

-- 先创建六类独立备份；后续事务失败时备份仍保留，便于审计和人工恢复。
CREATE TABLE bak_qmr_20261021_v3_config LIKE sys_workflow_config;
INSERT INTO bak_qmr_20261021_v3_config SELECT * FROM sys_workflow_config WHERE config_id = 101;
CREATE TABLE bak_qmr_20261021_v3_snapshot LIKE sys_workflow_config_snapshot;
INSERT INTO bak_qmr_20261021_v3_snapshot SELECT * FROM sys_workflow_config_snapshot WHERE snapshot_id = 129;
CREATE TABLE bak_qmr_20261021_v3_release LIKE sf_quality_monitor_release;
INSERT INTO bak_qmr_20261021_v3_release SELECT * FROM sf_quality_monitor_release WHERE release_id IN (16, 17);
CREATE TABLE bak_qmr_20261021_v3_instance LIKE sys_workflow_instance;
INSERT INTO bak_qmr_20261021_v3_instance SELECT * FROM sys_workflow_instance WHERE instance_id IN (146, 147);
CREATE TABLE bak_qmr_20261021_v3_task LIKE sys_workflow_task;
INSERT INTO bak_qmr_20261021_v3_task SELECT * FROM sys_workflow_task WHERE instance_id IN (146, 147);
CREATE TABLE bak_qmr_20261021_v3_log LIKE sys_workflow_log;
INSERT INTO bak_qmr_20261021_v3_log SELECT * FROM sys_workflow_log WHERE instance_id IN (146, 147);

DELETE FROM qmr_v3_migration_guard;
INSERT INTO qmr_v3_migration_guard
SELECT (SELECT COUNT(*) FROM bak_qmr_20261021_v3_config) = 1
   AND (SELECT COUNT(*) FROM bak_qmr_20261021_v3_snapshot) = 1
   AND (SELECT COUNT(*) FROM bak_qmr_20261021_v3_release) = 2
   AND (SELECT COUNT(*) FROM bak_qmr_20261021_v3_instance) = 2
   AND (SELECT COUNT(*) FROM bak_qmr_20261021_v3_task) = 12
   AND (SELECT COUNT(*) FROM bak_qmr_20261021_v3_log) = 27;

-- 配置节点：两组合并节点复用源节点字段，仅替换节点语义、区块、或签办理人和动作集合。
SET @qmr_v3_approval_close := JSON_REMOVE(JSON_MERGE_PATCH(
  JSON_EXTRACT(@qmr_v3_old_config, '$.nodes[3]'),
  JSON_OBJECT(
    'nodeCode', 'APPROVAL_CLOSE', 'name', '审批关闭', 'type', 1,
    'role', '项目经理、监造专员', 'operatorStrategy', 'role', 'signMode', 0,
    'sectionKeys', JSON_ARRAY('approval_parallel', 'monitor_approval'),
    'actions', JSON_ARRAY('submit', 'reject', 'communicate', 'upload', 'print', 'cc', 'close'),
    'operatorConfigs', JSON_OBJECT('role', JSON_OBJECT(
      'role', '', 'operatorRules', JSON_ARRAY(), 'operatorUsers', JSON_ARRAY(),
      'operatorUserIds', JSON_EXTRACT(@qmr_v3_handler_ids, '$')
    ))
  )), '$.roleId', '$.assignees'
);
SET @qmr_v3_monitor_approval_close := JSON_REMOVE(JSON_MERGE_PATCH(
  JSON_EXTRACT(@qmr_v3_old_config, '$.nodes[7]'),
  JSON_OBJECT(
    'nodeCode', 'MONITOR_APPROVAL_CLOSE', 'name', '监装审批关闭', 'type', 1,
    'role', '项目经理、监造专员', 'operatorStrategy', 'role', 'signMode', 0,
    'sectionKeys', JSON_ARRAY('monitor_confirmation', 'monitor_release_approval'),
    'actions', JSON_ARRAY('submit', 'withdraw', 'reject', 'rollback', 'communicate', 'upload', 'close'),
    'operatorConfigs', JSON_OBJECT('role', JSON_OBJECT(
      'role', '', 'operatorRules', JSON_ARRAY(), 'operatorUsers', JSON_ARRAY(),
      'operatorUserIds', JSON_EXTRACT(@qmr_v3_handler_ids, '$')
    ))
  )), '$.roleId', '$.assignees'
);
SET @qmr_v3_new_config := JSON_OBJECT(
  'sections', JSON_ARRAY(
    JSON_OBJECT('key','logistics_basic','name','物流发起','required',true),
    JSON_OBJECT('key','prep_files','name','放行准备','required',true),
    JSON_OBJECT('key','external_files','name','质量放行','required',true),
    JSON_OBJECT('key','approval_parallel','name','项目经理审批','required',false),
    JSON_OBJECT('key','monitor_approval','name','监造专员审批','required',true),
    JSON_OBJECT('key','monitor_preparation','name','监装准备','required',true),
    JSON_OBJECT('key','monitor_return','name','监装执行','required',true),
    JSON_OBJECT('key','monitor_confirmation','name','监装确认','required',false),
    JSON_OBJECT('key','monitor_release_approval','name','监装审批','required',true)
  ),
  'nodes', JSON_ARRAY(
    JSON_EXTRACT(@qmr_v3_old_config, '$.nodes[0]'),
    JSON_EXTRACT(@qmr_v3_old_config, '$.nodes[1]'),
    JSON_EXTRACT(@qmr_v3_old_config, '$.nodes[2]'),
    JSON_EXTRACT(@qmr_v3_approval_close, '$'),
    JSON_EXTRACT(@qmr_v3_old_config, '$.nodes[5]'),
    JSON_EXTRACT(@qmr_v3_old_config, '$.nodes[6]'),
    JSON_EXTRACT(@qmr_v3_monitor_approval_close, '$'),
    JSON_EXTRACT(@qmr_v3_old_config, '$.nodes[9]')
  ),
  'areaQualityMap', COALESCE(JSON_EXTRACT(@qmr_v3_old_config, '$.areaQualityMap'), JSON_ARRAY())
);

-- 发布快照和两个实例快照保留源快照中的冻结人员信息，并将两人的快照办理人合并。
SET @qmr_v3_snapshot_assignees := JSON_ARRAY(
  JSON_EXTRACT(@qmr_v3_old_snapshot, '$.nodes[3].assignees[0]'),
  JSON_EXTRACT(@qmr_v3_old_snapshot, '$.nodes[4].assignees[0]')
);
SET @qmr_v3_snapshot_approval_close := JSON_REMOVE(JSON_MERGE_PATCH(
  JSON_EXTRACT(@qmr_v3_old_snapshot, '$.nodes[3]'),
  JSON_OBJECT(
    'nodeCode', 'APPROVAL_CLOSE', 'name', '审批关闭', 'type', 1,
    'role', '项目经理、监造专员', 'operatorStrategy', 'role', 'signMode', 0,
    'sectionKeys', JSON_ARRAY('approval_parallel', 'monitor_approval'),
    'actions', JSON_ARRAY('submit', 'reject', 'communicate', 'upload', 'print', 'cc', 'close'),
    'assignees', JSON_EXTRACT(@qmr_v3_snapshot_assignees, '$'),
    'operatorConfigs', JSON_OBJECT('role', JSON_OBJECT(
      'role', '', 'operatorRules', JSON_ARRAY(), 'operatorUsers', JSON_ARRAY(),
      'operatorUserIds', JSON_EXTRACT(@qmr_v3_handler_ids, '$')
    ))
  )), '$.roleId'
);
SET @qmr_v3_snapshot_monitor_approval_close := JSON_REMOVE(JSON_MERGE_PATCH(
  JSON_EXTRACT(@qmr_v3_old_snapshot, '$.nodes[7]'),
  JSON_OBJECT(
    'nodeCode', 'MONITOR_APPROVAL_CLOSE', 'name', '监装审批关闭', 'type', 1,
    'role', '项目经理、监造专员', 'operatorStrategy', 'role', 'signMode', 0,
    'sectionKeys', JSON_ARRAY('monitor_confirmation', 'monitor_release_approval'),
    'actions', JSON_ARRAY('submit', 'withdraw', 'reject', 'rollback', 'communicate', 'upload', 'close'),
    'assignees', JSON_EXTRACT(@qmr_v3_snapshot_assignees, '$'),
    'operatorConfigs', JSON_OBJECT('role', JSON_OBJECT(
      'role', '', 'operatorRules', JSON_ARRAY(), 'operatorUsers', JSON_ARRAY(),
      'operatorUserIds', JSON_EXTRACT(@qmr_v3_handler_ids, '$')
    ))
  )), '$.roleId'
);
SET @qmr_v3_new_snapshot := JSON_OBJECT(
  'sections', JSON_EXTRACT(@qmr_v3_new_config, '$.sections'),
  'nodes', JSON_ARRAY(
    JSON_EXTRACT(@qmr_v3_old_snapshot, '$.nodes[0]'),
    JSON_EXTRACT(@qmr_v3_old_snapshot, '$.nodes[1]'),
    JSON_EXTRACT(@qmr_v3_old_snapshot, '$.nodes[2]'),
    JSON_EXTRACT(@qmr_v3_snapshot_approval_close, '$'),
    JSON_EXTRACT(@qmr_v3_old_snapshot, '$.nodes[5]'),
    JSON_EXTRACT(@qmr_v3_old_snapshot, '$.nodes[6]'),
    JSON_EXTRACT(@qmr_v3_snapshot_monitor_approval_close, '$'),
    JSON_EXTRACT(@qmr_v3_old_snapshot, '$.nodes[9]')
  ),
  'areaQualityMap', COALESCE(JSON_EXTRACT(@qmr_v3_old_snapshot, '$.areaQualityMap'), JSON_ARRAY())
);

START TRANSACTION;

UPDATE sys_workflow_config
SET version = 'v3.0', config_json = @qmr_v3_new_config, config_fingerprint = NULL,
    update_by = 'admin', update_time = NOW(),
    remark = 'v3.0 八节点流程；两个合并审批节点由项目经理和监造专员或签'
WHERE config_id = 101 AND flow_code = 'WF_QMJZ' AND form_key = 2 AND version = 'v2.0' AND del_flag = '0';
SET @qmr_v3_config_updated := ROW_COUNT();

UPDATE sys_workflow_config_snapshot
SET version = 'v3.0', config_snapshot = @qmr_v3_new_snapshot, config_fingerprint = NULL,
    remark = 'v3.0 八节点发布快照；两个合并审批节点为或签'
WHERE snapshot_id = 129 AND config_id = 101 AND version = 'v2.0' AND del_flag = '0';
SET @qmr_v3_snapshot_updated := ROW_COUNT();

UPDATE sf_quality_monitor_release
SET stage = 8,
    form_json = JSON_REMOVE(form_json, '$.data.projectManagerOperator'),
    update_by = 'admin', update_time = NOW()
WHERE release_id IN (16, 17) AND release_no IN ('QMJZ-001', 'QMJZ-002')
  AND workflow_instance_id IN (146, 147) AND stage = 10 AND del_flag = '0';
SET @qmr_v3_release_updated := ROW_COUNT();

UPDATE sys_workflow_instance
SET version = 'v3.0', current_node_index = 7, current_node_round = CASE instance_id WHEN 146 THEN 5 ELSE 8 END,
    current_node_code = 'COMPLETED', current_node_name = '完成', current_node_type = 3,
    config_snapshot = @qmr_v3_new_snapshot, update_by = 'admin', update_time = NOW()
WHERE instance_id IN (146, 147) AND config_id = 101 AND version = 'v2.0'
  AND current_node_index = 9 AND current_node_code = 'COMPLETED' AND del_flag = '0';
SET @qmr_v3_instance_updated := ROW_COUNT();

-- 普通任务只调整新索引和目标；合并节点按或签历史语义重写三组任务。
UPDATE sys_workflow_task
SET to_node_code = 'APPROVAL_CLOSE', to_node_name = '审批关闭', update_by = 'admin', update_time = NOW()
WHERE task_id IN (939, 940) AND node_code = 'EXTERNAL_INSPECTION';
UPDATE sys_workflow_task
SET node_round = 4, node_index = 3, node_code = 'APPROVAL_CLOSE', node_name = '审批关闭', sign_mode = 0,
    task_status = 3, action_code = NULL, opinion = NULL,
    to_node_code = CASE instance_id WHEN 146 THEN 'COMPLETED' ELSE 'MONITOR_PREPARATION' END,
    to_node_name = CASE instance_id WHEN 146 THEN '完成' ELSE '监装准备' END,
    operate_time = CASE instance_id WHEN 146 THEN '2026-10-21 17:14:42' ELSE '2026-10-21 17:15:02' END,
    remark = '节点已由HDT5办理', update_by = 'admin', update_time = NOW()
WHERE task_id IN (941, 942) AND node_code = 'PROJECT_MANAGER_APPROVAL' AND assignee_user_id = 128;
UPDATE sys_workflow_task
SET node_round = 4, node_index = 3, node_code = 'APPROVAL_CLOSE', node_name = '审批关闭', sign_mode = 0,
    update_by = 'admin', update_time = NOW()
WHERE task_id IN (943, 944) AND node_code = 'SUPERVISION_SPECIALIST_APPROVAL' AND assignee_user_id = 129;
UPDATE sys_workflow_task
SET node_round = 5, node_index = 4, update_by = 'admin', update_time = NOW()
WHERE task_id = 945 AND node_code = 'MONITOR_PREPARATION';
UPDATE sys_workflow_task
SET node_round = 6, node_index = 5, to_node_code = 'MONITOR_APPROVAL_CLOSE',
    to_node_name = '监装审批关闭', update_by = 'admin', update_time = NOW()
WHERE task_id = 946 AND node_code = 'MONITOR_RETURN';
UPDATE sys_workflow_task
SET node_round = 7, node_index = 6, node_code = 'MONITOR_APPROVAL_CLOSE', node_name = '监装审批关闭', sign_mode = 0,
    task_status = 3, action_code = NULL, opinion = NULL,
    to_node_code = 'COMPLETED', to_node_name = '完成', operate_time = '2026-10-21 17:16:30',
    remark = '节点已由HDT5办理', update_by = 'admin', update_time = NOW()
WHERE task_id = 947 AND node_code = 'MONITOR_CONFIRMATION' AND assignee_user_id = 128;
UPDATE sys_workflow_task
SET node_round = 7, node_index = 6, node_code = 'MONITOR_APPROVAL_CLOSE', node_name = '监装审批关闭', sign_mode = 0,
    update_by = 'admin', update_time = NOW()
WHERE task_id = 948 AND node_code = 'MONITOR_APPROVAL' AND assignee_user_id = 129;

UPDATE sys_workflow_log SET flow_version = 'v3.0' WHERE log_id BETWEEN 1544 AND 1570 AND instance_id IN (146, 147);
UPDATE sys_workflow_log
SET to_node_code = 'APPROVAL_CLOSE', to_node_name = '审批关闭', process_content = '提交，流转至审批关闭'
WHERE log_id IN (1553, 1555);
UPDATE sys_workflow_log
SET node_round = 4, node_index = 3, node_code = 'APPROVAL_CLOSE', node_name = '审批关闭', node_type = 1,
    to_node_code = CASE instance_id WHEN 146 THEN 'COMPLETED' ELSE 'MONITOR_PREPARATION' END,
    to_node_name = CASE instance_id WHEN 146 THEN '完成' ELSE '监装准备' END,
    operator_type = 1, operator_user_id = NULL, operator_user_name = '系统',
    operator_role_id = NULL, operator_role_name = NULL,
    event_type = 14, result_type = 3, process_content = '因HDT5已办理，HDT4的待办已取消', opinion = NULL,
    operate_time = CASE instance_id WHEN 146 THEN '2026-10-21 17:14:43' ELSE '2026-10-21 17:15:02' END
WHERE log_id IN (1556, 1557) AND task_id IN (941, 942);
UPDATE sys_workflow_log
SET node_round = 4, node_index = 3, node_code = 'APPROVAL_CLOSE', node_name = '审批关闭', node_type = 1
WHERE log_id IN (1558, 1559, 1561, 1562) AND task_id IN (943, 944);
UPDATE sys_workflow_log SET process_content = '提交，流转至完成' WHERE log_id = 1559;
UPDATE sys_workflow_log SET process_content = '提交，流转至监装准备' WHERE log_id = 1562;
UPDATE sys_workflow_log SET node_round = 5, node_index = 7 WHERE log_id = 1560 AND node_code = 'COMPLETED';
UPDATE sys_workflow_log SET node_round = 5, node_index = 4 WHERE log_id IN (1563, 1564) AND node_code = 'MONITOR_PREPARATION';
UPDATE sys_workflow_log SET process_content = '提交，流转至监装执行' WHERE log_id = 1564;
UPDATE sys_workflow_log
SET node_round = 6, node_index = 5, to_node_code = IF(to_node_code IS NULL, NULL, 'MONITOR_APPROVAL_CLOSE'),
    to_node_name = IF(to_node_name IS NULL, NULL, '监装审批关闭'),
    process_content = IF(log_id = 1566, '提交，流转至监装审批关闭', process_content)
WHERE log_id IN (1565, 1566) AND node_code = 'MONITOR_RETURN';
UPDATE sys_workflow_log
SET node_round = 7, node_index = 6, node_code = 'MONITOR_APPROVAL_CLOSE', node_name = '监装审批关闭', node_type = 1,
    to_node_code = 'COMPLETED', to_node_name = '完成',
    operator_type = 1, operator_user_id = NULL, operator_user_name = '系统',
    operator_role_id = NULL, operator_role_name = NULL,
    event_type = 14, result_type = 3, process_content = '因HDT5已办理，HDT4的待办已取消', opinion = NULL,
    operate_time = '2026-10-21 17:16:31'
WHERE log_id = 1567 AND task_id = 947;
UPDATE sys_workflow_log
SET node_round = 7, node_index = 6, node_code = 'MONITOR_APPROVAL_CLOSE', node_name = '监装审批关闭', node_type = 1
WHERE log_id IN (1568, 1569) AND task_id = 948;
UPDATE sys_workflow_log SET process_content = '提交，流转至完成' WHERE log_id = 1569;
UPDATE sys_workflow_log SET node_round = 8, node_index = 7 WHERE log_id = 1570 AND node_code = 'COMPLETED';

-- 事务内后置断言：不满足即由 CHECK 约束终止，调用方应执行 ROLLBACK。
DELETE FROM qmr_v3_migration_guard;
INSERT INTO qmr_v3_migration_guard
SELECT @qmr_v3_config_updated = 1 AND @qmr_v3_snapshot_updated = 1
   AND @qmr_v3_release_updated = 2 AND @qmr_v3_instance_updated = 2
   AND (SELECT COUNT(*) FROM sys_workflow_config WHERE config_id = 101 AND version = 'v3.0'
        AND JSON_LENGTH(config_json, '$.nodes') = 8
        AND JSON_UNQUOTE(JSON_EXTRACT(config_json, '$.nodes[3].nodeCode')) = 'APPROVAL_CLOSE'
        AND JSON_UNQUOTE(JSON_EXTRACT(config_json, '$.nodes[6].nodeCode')) = 'MONITOR_APPROVAL_CLOSE'
        AND JSON_EXTRACT(config_json, '$.nodes[3].signMode') = 0
        AND JSON_EXTRACT(config_json, '$.nodes[6].signMode') = 0
        AND JSON_LENGTH(config_json, '$.nodes[3].sectionKeys') = 2
        AND JSON_LENGTH(config_json, '$.nodes[6].sectionKeys') = 2
        AND JSON_EXTRACT(config_json, '$.sections[3].required') = false
        AND JSON_EXTRACT(config_json, '$.sections[7].required') = false
        AND JSON_EXTRACT(config_json, '$.nodes[3].operatorConfigs.role.operatorUserIds') = JSON_ARRAY(128,129)
        AND JSON_EXTRACT(config_json, '$.nodes[6].operatorConfigs.role.operatorUserIds') = JSON_ARRAY(128,129)
        AND JSON_SEARCH(config_json, 'one', 'PROJECT_MANAGER_APPROVAL', NULL, '$.nodes[*].nodeCode') IS NULL
        AND JSON_SEARCH(config_json, 'one', 'SUPERVISION_SPECIALIST_APPROVAL', NULL, '$.nodes[*].nodeCode') IS NULL
        AND JSON_SEARCH(config_json, 'one', 'MONITOR_CONFIRMATION', NULL, '$.nodes[*].nodeCode') IS NULL
        AND JSON_SEARCH(config_json, 'one', 'MONITOR_APPROVAL', NULL, '$.nodes[*].nodeCode') IS NULL) = 1
   AND (SELECT COUNT(*) FROM sys_workflow_config_snapshot WHERE snapshot_id = 129 AND version = 'v3.0'
        AND JSON_LENGTH(config_snapshot, '$.nodes') = 8
        AND JSON_LENGTH(config_snapshot, '$.nodes[3].assignees') = 2
        AND JSON_LENGTH(config_snapshot, '$.nodes[6].assignees') = 2
        AND JSON_SEARCH(config_snapshot, 'one', 'PROJECT_MANAGER_APPROVAL', NULL, '$.nodes[*].nodeCode') IS NULL
        AND JSON_SEARCH(config_snapshot, 'one', 'SUPERVISION_SPECIALIST_APPROVAL', NULL, '$.nodes[*].nodeCode') IS NULL
        AND JSON_SEARCH(config_snapshot, 'one', 'MONITOR_CONFIRMATION', NULL, '$.nodes[*].nodeCode') IS NULL
        AND JSON_SEARCH(config_snapshot, 'one', 'MONITOR_APPROVAL', NULL, '$.nodes[*].nodeCode') IS NULL) = 1;
DELETE FROM qmr_v3_migration_guard;
INSERT INTO qmr_v3_migration_guard
SELECT (SELECT COUNT(*) FROM sf_quality_monitor_release WHERE release_id IN (16,17) AND stage = 8
        AND JSON_CONTAINS_PATH(form_json, 'one', '$.data.projectManagerOperator') = 0) = 2
   AND (SELECT COUNT(*) FROM sys_workflow_instance WHERE instance_id IN (146,147) AND version = 'v3.0'
        AND current_node_index = 7 AND current_node_code = 'COMPLETED'
        AND JSON_LENGTH(config_snapshot, '$.nodes') = 8
        AND JSON_SEARCH(config_snapshot, 'one', 'PROJECT_MANAGER_APPROVAL', NULL, '$.nodes[*].nodeCode') IS NULL
        AND JSON_SEARCH(config_snapshot, 'one', 'SUPERVISION_SPECIALIST_APPROVAL', NULL, '$.nodes[*].nodeCode') IS NULL
        AND JSON_SEARCH(config_snapshot, 'one', 'MONITOR_CONFIRMATION', NULL, '$.nodes[*].nodeCode') IS NULL
        AND JSON_SEARCH(config_snapshot, 'one', 'MONITOR_APPROVAL', NULL, '$.nodes[*].nodeCode') IS NULL) = 2
   AND (SELECT current_node_round FROM sys_workflow_instance WHERE instance_id = 146) = 5
   AND (SELECT current_node_round FROM sys_workflow_instance WHERE instance_id = 147) = 8;
DELETE FROM qmr_v3_migration_guard;
INSERT INTO qmr_v3_migration_guard
SELECT (SELECT COUNT(*) FROM sys_workflow_task WHERE instance_id IN (146,147) AND del_flag = '0') = 12
   AND (SELECT COUNT(*) FROM sys_workflow_task WHERE task_id IN (941,942,947)
        AND task_status = 3 AND action_code IS NULL AND opinion IS NULL AND remark = '节点已由HDT5办理') = 3
   AND (SELECT COUNT(*) FROM sys_workflow_task WHERE task_id IN (943,944,948)
        AND task_status = 1 AND action_code = 'submit') = 3
   AND (SELECT COUNT(*) FROM sys_workflow_task WHERE instance_id IN (146,147)
        AND node_code IN ('PROJECT_MANAGER_APPROVAL','SUPERVISION_SPECIALIST_APPROVAL','MONITOR_CONFIRMATION','MONITOR_APPROVAL')) = 0
   AND (SELECT COUNT(*) FROM (
        SELECT instance_id, node_round, node_code,
               SUM(task_status = 1) AS done_count, SUM(task_status = 3) AS cancelled_count, COUNT(*) AS task_count
        FROM sys_workflow_task
        WHERE instance_id IN (146,147) AND node_code IN ('APPROVAL_CLOSE','MONITOR_APPROVAL_CLOSE')
        GROUP BY instance_id, node_round, node_code
        HAVING task_count = 2 AND done_count = 1 AND cancelled_count = 1
      ) merged_task_groups) = 3;
DELETE FROM qmr_v3_migration_guard;
INSERT INTO qmr_v3_migration_guard
SELECT (SELECT COUNT(*) FROM sys_workflow_log WHERE instance_id IN (146,147) AND del_flag = '0') = 27
   AND (SELECT COUNT(*) FROM sys_workflow_log WHERE instance_id IN (146,147) AND flow_version = 'v3.0') = 27
   AND (SELECT COUNT(*) FROM sys_workflow_log WHERE log_id IN (1556,1557,1567)
        AND operator_type = 1 AND operator_user_id IS NULL AND operator_user_name = '系统'
        AND event_type = 14 AND result_type = 3 AND opinion IS NULL) = 3
   AND (SELECT COUNT(*) FROM sys_workflow_log WHERE instance_id IN (146,147)
        AND (node_code IN ('PROJECT_MANAGER_APPROVAL','SUPERVISION_SPECIALIST_APPROVAL','MONITOR_CONFIRMATION','MONITOR_APPROVAL')
          OR to_node_code IN ('PROJECT_MANAGER_APPROVAL','SUPERVISION_SPECIALIST_APPROVAL','MONITOR_CONFIRMATION','MONITOR_APPROVAL'))) = 0
   AND (SELECT COUNT(*) FROM sys_workflow_log WHERE log_id = 1560 AND node_round = 5 AND node_index = 7) = 1
   AND (SELECT COUNT(*) FROM sys_workflow_log WHERE log_id = 1570 AND node_round = 8 AND node_index = 7) = 1;

COMMIT;

ALTER TABLE sf_quality_monitor_release
  MODIFY COLUMN stage tinyint NOT NULL DEFAULT 1
  COMMENT '业务阶段：1物流发起 2放行准备 3质量放行 4审批关闭 5监装准备 6监装执行 7监装审批关闭 8完成';

DELETE FROM qmr_v3_migration_guard;
INSERT INTO qmr_v3_migration_guard
SELECT column_comment = '业务阶段：1物流发起 2放行准备 3质量放行 4审批关闭 5监装准备 6监装执行 7监装审批关闭 8完成'
FROM information_schema.columns
WHERE table_schema = DATABASE() AND table_name = 'sf_quality_monitor_release' AND column_name = 'stage';

SELECT config_id, version, status, JSON_LENGTH(config_json, '$.nodes') AS node_count, config_fingerprint
FROM sys_workflow_config WHERE config_id = 101;
SELECT snapshot_id, version, JSON_LENGTH(config_snapshot, '$.nodes') AS node_count, config_fingerprint
FROM sys_workflow_config_snapshot WHERE snapshot_id = 129;
SELECT release_id, release_no, status, stage, enable_monitor, monitor_status, workflow_instance_id
FROM sf_quality_monitor_release WHERE release_id IN (16,17) ORDER BY release_id;
SELECT instance_id, version, current_node_index, current_node_code, current_node_round, instance_status
FROM sys_workflow_instance WHERE instance_id IN (146,147) ORDER BY instance_id;
SELECT node_code, task_status, COUNT(*) AS task_count
FROM sys_workflow_task WHERE instance_id IN (146,147) GROUP BY node_code, task_status ORDER BY MIN(node_index), task_status;
SELECT flow_version, event_type, result_type, COUNT(*) AS log_count
FROM sys_workflow_log WHERE instance_id IN (146,147) GROUP BY flow_version, event_type, result_type ORDER BY event_type, result_type;

DROP TEMPORARY TABLE qmr_v3_migration_guard;

-- 回滚段（仅在迁移后未产生新质量监装放行事实时，由 DBA 取消注释并整段执行）：
-- START TRANSACTION;
-- DELETE FROM sys_workflow_log WHERE instance_id IN (146,147);
-- DELETE FROM sys_workflow_task WHERE instance_id IN (146,147);
-- DELETE FROM sys_workflow_instance WHERE instance_id IN (146,147);
-- DELETE FROM sf_quality_monitor_release WHERE release_id IN (16,17);
-- DELETE FROM sys_workflow_config_snapshot WHERE snapshot_id = 129;
-- DELETE FROM sys_workflow_config WHERE config_id = 101;
-- INSERT INTO sys_workflow_config SELECT * FROM bak_qmr_20261021_v3_config;
-- INSERT INTO sys_workflow_config_snapshot SELECT * FROM bak_qmr_20261021_v3_snapshot;
-- INSERT INTO sf_quality_monitor_release SELECT * FROM bak_qmr_20261021_v3_release;
-- INSERT INTO sys_workflow_instance SELECT * FROM bak_qmr_20261021_v3_instance;
-- INSERT INTO sys_workflow_task SELECT * FROM bak_qmr_20261021_v3_task;
-- INSERT INTO sys_workflow_log SELECT * FROM bak_qmr_20261021_v3_log;
-- COMMIT;
-- ALTER TABLE sf_quality_monitor_release
--   MODIFY COLUMN stage tinyint NOT NULL DEFAULT 1
--   COMMENT '业务阶段：1物流发起 2放行准备 3质量放行 4项目经理审批 5监造专员审批 6监装准备 7监装执行 8监装确认 9监装审批 10完成';
