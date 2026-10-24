-- WF_QMJZ 附件协作人升级（MySQL 8）。仅在 v3 八节点迁移完成后执行；先停用本流程写入并备份数据库。
-- 本脚本只改草稿配置及运行中实例尚未经过的节点，不改旧发布快照、已完成任务或流程日志。
-- 执行后管理员在流程配置页核对两个节点：办理人 T5、指定上传人 T4，再保存并发布。
-- 备份表永久保留供核对；重复执行会在前置条件或建备份表时停止。

-- 先输出逐实例核对清单；任一项与预期不符，下面的过程会整体停止，不猜测人员替换。
SELECT i.instance_id, i.current_node_index, i.current_node_code, i.current_node_round,
       JSON_EXTRACT(i.config_snapshot, '$.nodes[3].assignees') AS node4_assignees,
       JSON_EXTRACT(i.config_snapshot, '$.nodes[6].assignees') AS node7_assignees,
       (SELECT COUNT(*) FROM sys_workflow_task t WHERE t.instance_id = i.instance_id
          AND t.node_round = i.current_node_round AND t.record_type = 0
          AND t.task_status = 0 AND t.del_flag = '0') AS current_handler_tasks
FROM sys_workflow_instance i
WHERE i.flow_code = 'WF_QMJZ' AND i.form_key = 2 AND i.instance_status = 0
  AND i.current_node_index <= 6 AND i.del_flag = '0'
ORDER BY i.instance_id;

DROP PROCEDURE IF EXISTS qmr_attachment_collaboration_upgrade;
DELIMITER $$
CREATE PROCEDURE qmr_attachment_collaboration_upgrade()
BEGIN
  DECLARE v_bad BIGINT DEFAULT 0;
  DECLARE EXIT HANDLER FOR SQLEXCEPTION
  BEGIN
    ROLLBACK;
    RESIGNAL;
  END;

  SELECT COUNT(*) INTO v_bad FROM sys_workflow_config
  WHERE flow_code = 'WF_QMJZ' AND form_key = 2 AND del_flag = '0'
    AND JSON_LENGTH(config_json, '$.nodes') = 8
    AND JSON_UNQUOTE(JSON_EXTRACT(config_json, '$.nodes[3].nodeCode')) = 'APPROVAL_CLOSE'
    AND JSON_UNQUOTE(JSON_EXTRACT(config_json, '$.nodes[6].nodeCode')) = 'MONITOR_APPROVAL_CLOSE'
    AND JSON_UNQUOTE(JSON_EXTRACT(config_json, '$.nodes[3].operatorStrategy')) = 'role'
    AND JSON_UNQUOTE(JSON_EXTRACT(config_json, '$.nodes[6].operatorStrategy')) = 'role'
    AND JSON_EXTRACT(config_json, '$.nodes[3].operatorConfigs.role.operatorUserIds') = JSON_ARRAY(128,129)
    AND JSON_EXTRACT(config_json, '$.nodes[6].operatorConfigs.role.operatorUserIds') = JSON_ARRAY(128,129)
    AND JSON_LENGTH(config_json, '$.nodes[3].operatorConfigs.role.operatorRules') = 0
    AND JSON_LENGTH(config_json, '$.nodes[6].operatorConfigs.role.operatorRules') = 0
    AND JSON_LENGTH(config_json, '$.nodes[3].operatorConfigs.role.operatorUsers') = 0
    AND JSON_LENGTH(config_json, '$.nodes[6].operatorConfigs.role.operatorUsers') = 0
    AND JSON_CONTAINS_PATH(config_json, 'one', '$.nodes[3].attachmentUploaderUserId', '$.nodes[6].attachmentUploaderUserId') = 0;
  IF v_bad <> 1 THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'WF_QMJZ 配置版本、节点或人员不符合升级前置条件'; END IF;

  SELECT COUNT(*) INTO v_bad FROM sys_user
  WHERE user_id IN (128,129) AND status = '0' AND del_flag = '0' AND active_flag = 'Y';
  IF v_bad <> 2 THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'T4/T5 用户不存在或已停用'; END IF;

  -- 逐实例检查尚未经过的目标节点。快照办理人必须恰好是 T4、T5，且次序与 v3 一致。
  SELECT COUNT(*) INTO v_bad FROM sys_workflow_instance i
  WHERE i.flow_code = 'WF_QMJZ' AND i.form_key = 2 AND i.instance_status = 0 AND i.del_flag = '0'
    AND i.current_node_index <= 6
    AND (NOT (i.config_id <=> (SELECT config_id FROM sys_workflow_config WHERE flow_code = 'WF_QMJZ' AND form_key = 2 AND del_flag = '0'))
      OR NOT (JSON_LENGTH(i.config_snapshot, '$.nodes') <=> 8)
      OR (i.current_node_index <= 3 AND (
        NOT (JSON_UNQUOTE(JSON_EXTRACT(i.config_snapshot, '$.nodes[3].nodeCode')) <=> 'APPROVAL_CLOSE')
        OR NOT (JSON_LENGTH(i.config_snapshot, '$.nodes[3].assignees') <=> 2)
        OR NOT (JSON_UNQUOTE(JSON_EXTRACT(i.config_snapshot, '$.nodes[3].assignees[0].userId')) <=> '128')
        OR NOT (JSON_UNQUOTE(JSON_EXTRACT(i.config_snapshot, '$.nodes[3].assignees[1].userId')) <=> '129')
        OR NOT (JSON_EXTRACT(i.config_snapshot, '$.nodes[3].operatorConfigs.role.operatorUserIds') <=> JSON_ARRAY(128,129))))
      OR (i.current_node_index <= 6 AND (
        NOT (JSON_UNQUOTE(JSON_EXTRACT(i.config_snapshot, '$.nodes[6].nodeCode')) <=> 'MONITOR_APPROVAL_CLOSE')
        OR NOT (JSON_LENGTH(i.config_snapshot, '$.nodes[6].assignees') <=> 2)
        OR NOT (JSON_UNQUOTE(JSON_EXTRACT(i.config_snapshot, '$.nodes[6].assignees[0].userId')) <=> '128')
        OR NOT (JSON_UNQUOTE(JSON_EXTRACT(i.config_snapshot, '$.nodes[6].assignees[1].userId')) <=> '129')
        OR NOT (JSON_EXTRACT(i.config_snapshot, '$.nodes[6].operatorConfigs.role.operatorUserIds') <=> JSON_ARRAY(128,129)))));
  IF v_bad <> 0 THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '存在人员或节点快照不符合预期的运行实例，请逐条核对'; END IF;

  -- 正停在第 4/7 节点时，必须恰好有两条未办办理任务，不得存在同轮上传待办。
  SELECT COUNT(*) INTO v_bad FROM sys_workflow_instance i
  WHERE i.flow_code = 'WF_QMJZ' AND i.form_key = 2 AND i.instance_status = 0 AND i.del_flag = '0'
    AND i.current_node_index IN (3,6)
    AND (NOT (i.current_node_code <=> IF(i.current_node_index = 3, 'APPROVAL_CLOSE', 'MONITOR_APPROVAL_CLOSE'))
      OR (SELECT COUNT(*) FROM sys_workflow_task t WHERE t.instance_id = i.instance_id
          AND t.node_round = i.current_node_round AND t.node_index = i.current_node_index
          AND t.record_type = 0 AND t.task_status = 0 AND t.del_flag = '0') <> 2
      OR (SELECT COUNT(*) FROM sys_workflow_task t WHERE t.instance_id = i.instance_id
          AND t.node_round = i.current_node_round AND t.node_index = i.current_node_index
          AND t.record_type = 0 AND t.task_status = 0 AND t.assignee_user_id IN (128,129) AND t.del_flag = '0') <> 2
      OR EXISTS (SELECT 1 FROM sys_workflow_task t WHERE t.instance_id = i.instance_id
          AND t.node_round = i.current_node_round AND t.node_index = i.current_node_index
          AND t.record_type = 0 AND t.task_status = 0 AND t.del_flag = '0'
          AND (NOT (t.node_code <=> i.current_node_code) OR t.notify_status <> 1))
      OR EXISTS (SELECT 1 FROM sys_workflow_task t WHERE t.instance_id = i.instance_id
          AND t.node_round = i.current_node_round AND t.record_type = 2
          AND t.action_code = 'attachmentUpload' AND t.del_flag = '0'));
  IF v_bad <> 0 THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '当前节点任务状态不符合预期，请逐条核对'; END IF;

  CREATE TABLE bak_qmr_20261021_attachment_config LIKE sys_workflow_config;
  CREATE TABLE bak_qmr_20261021_attachment_instance LIKE sys_workflow_instance;
  CREATE TABLE bak_qmr_20261021_attachment_task LIKE sys_workflow_task;
  INSERT INTO bak_qmr_20261021_attachment_config
    SELECT * FROM sys_workflow_config WHERE flow_code = 'WF_QMJZ' AND form_key = 2 AND del_flag = '0';
  INSERT INTO bak_qmr_20261021_attachment_instance
    SELECT * FROM sys_workflow_instance WHERE flow_code = 'WF_QMJZ' AND form_key = 2
      AND instance_status = 0 AND current_node_index <= 6 AND del_flag = '0';
  INSERT INTO bak_qmr_20261021_attachment_task
    SELECT t.* FROM sys_workflow_task t JOIN bak_qmr_20261021_attachment_instance i ON i.instance_id = t.instance_id
    WHERE t.node_round = i.current_node_round AND t.node_index = i.current_node_index
      AND i.current_node_index IN (3,6) AND t.task_status = 0 AND t.del_flag = '0';

  START TRANSACTION;
  UPDATE sys_workflow_config
  SET config_json = JSON_SET(config_json,
        '$.nodes[3].role', '监造专员', '$.nodes[3].operatorConfigs.role.operatorUserIds', JSON_ARRAY(129),
        '$.nodes[3].attachmentUploaderUserId', 128,
        '$.nodes[6].role', '监造专员', '$.nodes[6].operatorConfigs.role.operatorUserIds', JSON_ARRAY(129),
        '$.nodes[6].attachmentUploaderUserId', 128),
      config_fingerprint = NULL, update_by = 'qmr_attachment_migration', update_time = NOW()
  WHERE flow_code = 'WF_QMJZ' AND form_key = 2 AND del_flag = '0';

  UPDATE sys_workflow_instance i
  SET i.config_snapshot = JSON_SET(i.config_snapshot,
        '$.nodes[3].role', '监造专员', '$.nodes[3].operatorConfigs.role.operatorUserIds', JSON_ARRAY(129),
        '$.nodes[3].attachmentUploaderUserId', 128,
        '$.nodes[3].attachmentUploader', JSON_EXTRACT(i.config_snapshot, '$.nodes[3].assignees[0]'),
        '$.nodes[3].assignees', JSON_ARRAY(JSON_EXTRACT(i.config_snapshot, '$.nodes[3].assignees[1]'))),
      i.update_by = 'qmr_attachment_migration', i.update_time = NOW()
  WHERE i.flow_code = 'WF_QMJZ' AND i.form_key = 2 AND i.instance_status = 0
    AND i.current_node_index <= 3 AND i.del_flag = '0';

  UPDATE sys_workflow_instance i
  SET i.config_snapshot = JSON_SET(i.config_snapshot,
        '$.nodes[6].role', '监造专员', '$.nodes[6].operatorConfigs.role.operatorUserIds', JSON_ARRAY(129),
        '$.nodes[6].attachmentUploaderUserId', 128,
        '$.nodes[6].attachmentUploader', JSON_EXTRACT(i.config_snapshot, '$.nodes[6].assignees[0]'),
        '$.nodes[6].assignees', JSON_ARRAY(JSON_EXTRACT(i.config_snapshot, '$.nodes[6].assignees[1]'))),
      i.update_by = 'qmr_attachment_migration', i.update_time = NOW()
  WHERE i.flow_code = 'WF_QMJZ' AND i.form_key = 2 AND i.instance_status = 0
    AND i.current_node_index <= 6 AND i.del_flag = '0';

  UPDATE sys_workflow_task t
  JOIN sys_workflow_instance i ON i.instance_id = t.instance_id
  SET t.record_type = 2, t.action_code = 'attachmentUpload', t.assignee_role_id = NULL,
      t.assignee_role_name = NULL, t.due_time = NULL, t.due_soon_time = NULL,
      t.deadline_remind_stage = 0, t.remark = '附件协作上传待办',
      t.update_by = 'qmr_attachment_migration', t.update_time = NOW()
  WHERE i.flow_code = 'WF_QMJZ' AND i.form_key = 2 AND i.instance_status = 0
    AND i.current_node_index IN (3,6) AND i.del_flag = '0'
    AND t.node_round = i.current_node_round AND t.node_index = i.current_node_index
    AND t.record_type = 0 AND t.task_status = 0 AND t.assignee_user_id = 128 AND t.del_flag = '0';

  UPDATE sys_workflow_instance i
  JOIN sys_workflow_task t ON t.instance_id = i.instance_id AND t.node_round = i.current_node_round
    AND t.node_index = i.current_node_index AND t.record_type = 0 AND t.task_status = 0
    AND t.assignee_user_id = 129 AND t.del_flag = '0'
  SET i.current_node_role = '监造专员', i.current_assignee = '129',
      i.current_assignee_name = t.assignee_user_name
  WHERE i.flow_code = 'WF_QMJZ' AND i.form_key = 2 AND i.instance_status = 0
    AND i.current_node_index IN (3,6) AND i.del_flag = '0';

  SELECT COUNT(*) INTO v_bad FROM sys_workflow_config
  WHERE flow_code = 'WF_QMJZ' AND form_key = 2 AND del_flag = '0'
    AND JSON_EXTRACT(config_json, '$.nodes[3].operatorConfigs.role.operatorUserIds') = JSON_ARRAY(129)
    AND JSON_EXTRACT(config_json, '$.nodes[6].operatorConfigs.role.operatorUserIds') = JSON_ARRAY(129)
    AND JSON_UNQUOTE(JSON_EXTRACT(config_json, '$.nodes[3].attachmentUploaderUserId')) = '128'
    AND JSON_UNQUOTE(JSON_EXTRACT(config_json, '$.nodes[6].attachmentUploaderUserId')) = '128';
  IF v_bad <> 1 THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '配置升级后校验失败，事务已回滚'; END IF;

  SELECT COUNT(*) INTO v_bad FROM bak_qmr_20261021_attachment_instance b
  JOIN sys_workflow_instance i ON i.instance_id = b.instance_id
  WHERE (b.current_node_index <= 3 AND (NOT (JSON_UNQUOTE(JSON_EXTRACT(i.config_snapshot, '$.nodes[3].attachmentUploaderUserId')) <=> '128')
      OR NOT (JSON_LENGTH(i.config_snapshot, '$.nodes[3].assignees') <=> 1)))
    OR (NOT (JSON_UNQUOTE(JSON_EXTRACT(i.config_snapshot, '$.nodes[6].attachmentUploaderUserId')) <=> '128')
      OR NOT (JSON_LENGTH(i.config_snapshot, '$.nodes[6].assignees') <=> 1))
    OR (b.current_node_index IN (3,6) AND (NOT (i.current_assignee <=> '129')
      OR (SELECT COUNT(*) FROM sys_workflow_task t WHERE t.instance_id = i.instance_id
          AND t.node_round = i.current_node_round AND t.assignee_user_id = 128
          AND t.record_type = 2 AND t.action_code = 'attachmentUpload' AND t.task_status = 0) <> 1));
  IF v_bad <> 0 THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '升级后校验失败，事务已回滚'; END IF;
  COMMIT;
END$$
DELIMITER ;

CALL qmr_attachment_collaboration_upgrade();
DROP PROCEDURE qmr_attachment_collaboration_upgrade;

-- 核对：下列查询应无异常；留存查询结果后再由管理员保存、发布新配置。
SELECT config_id, version, JSON_EXTRACT(config_json, '$.nodes[3].operatorConfigs.role.operatorUserIds') AS node4_handlers,
       JSON_EXTRACT(config_json, '$.nodes[3].attachmentUploaderUserId') AS node4_uploader,
       JSON_EXTRACT(config_json, '$.nodes[6].operatorConfigs.role.operatorUserIds') AS node7_handlers,
       JSON_EXTRACT(config_json, '$.nodes[6].attachmentUploaderUserId') AS node7_uploader
FROM sys_workflow_config WHERE flow_code = 'WF_QMJZ' AND form_key = 2 AND del_flag = '0';
SELECT i.instance_id, i.current_node_code, i.current_assignee, t.task_id, t.assignee_user_id,
       t.record_type, t.action_code, t.task_status
FROM sys_workflow_instance i JOIN sys_workflow_task t ON t.instance_id = i.instance_id
  AND t.node_round = i.current_node_round AND t.node_index = i.current_node_index
WHERE i.flow_code = 'WF_QMJZ' AND i.form_key = 2 AND i.instance_status = 0
  AND i.current_node_index IN (3,6) AND t.task_status = 0 AND t.del_flag = '0'
ORDER BY i.instance_id, t.assignee_user_id;
