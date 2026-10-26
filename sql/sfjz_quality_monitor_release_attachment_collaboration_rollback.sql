-- 仅用于升级后、管理员尚未保存发布且实例/任务尚未继续办理时的即时回滚。
-- 先停用 WF_QMJZ 写入并确认三个 bak_qmr_20261021_attachment_* 备份表完整。
-- 若已有上传、审批推进或新发布版本，本脚本主动拒绝；须按实际数据人工制定前滚/回滚方案。
DROP PROCEDURE IF EXISTS qmr_attachment_collaboration_rollback;
DELIMITER $$
CREATE PROCEDURE qmr_attachment_collaboration_rollback()
BEGIN
  DECLARE v_bad BIGINT DEFAULT 0;
  DECLARE EXIT HANDLER FOR SQLEXCEPTION
  BEGIN
    ROLLBACK;
    RESIGNAL;
  END;

  SELECT COUNT(*) INTO v_bad FROM bak_qmr_20261021_attachment_config;
  IF v_bad <> 1 THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '配置备份不完整'; END IF;
  SELECT COUNT(*) INTO v_bad FROM bak_qmr_20261021_attachment_config b
  JOIN sys_workflow_config c ON c.config_id = b.config_id
  WHERE c.update_by = 'qmr_attachment_migration'
    AND JSON_UNQUOTE(JSON_EXTRACT(c.config_json, '$.nodes[3].attachmentUploaderUserId')) = '128'
    AND JSON_UNQUOTE(JSON_EXTRACT(c.config_json, '$.nodes[6].attachmentUploaderUserId')) = '128';
  IF v_bad <> 1 THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '配置已被其他操作修改，停止回滚'; END IF;

  SELECT COUNT(*) INTO v_bad FROM bak_qmr_20261021_attachment_instance b
  LEFT JOIN sys_workflow_instance i ON i.instance_id = b.instance_id
  WHERE i.instance_id IS NULL OR i.instance_status <> 0
    OR i.current_node_index <> b.current_node_index OR i.current_node_round <> b.current_node_round
    OR i.update_by <> 'qmr_attachment_migration';
  IF v_bad <> 0 THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '实例已推进或改变，停止回滚'; END IF;

  SELECT COUNT(*) INTO v_bad FROM bak_qmr_20261021_attachment_task b
  LEFT JOIN sys_workflow_task t ON t.task_id = b.task_id
  WHERE t.task_id IS NULL OR t.task_status <> 0
    OR (b.assignee_user_id = 128 AND (t.record_type <> 2 OR t.action_code <> 'attachmentUpload'
        OR t.update_by <> 'qmr_attachment_migration'))
    OR (b.assignee_user_id = 129 AND (t.record_type <> b.record_type OR t.task_status <> b.task_status));
  IF v_bad <> 0 THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '当前节点任务已变化，停止回滚'; END IF;

  START TRANSACTION;
  UPDATE sys_workflow_config c JOIN bak_qmr_20261021_attachment_config b ON b.config_id = c.config_id
  SET c.config_json = b.config_json, c.config_fingerprint = b.config_fingerprint,
      c.update_by = b.update_by, c.update_time = b.update_time;

  UPDATE sys_workflow_instance i JOIN bak_qmr_20261021_attachment_instance b ON b.instance_id = i.instance_id
  SET i.config_snapshot = b.config_snapshot, i.current_node_role = b.current_node_role,
      i.current_assignee = b.current_assignee, i.current_assignee_name = b.current_assignee_name,
      i.update_by = b.update_by, i.update_time = b.update_time;

  UPDATE sys_workflow_task t JOIN bak_qmr_20261021_attachment_task b ON b.task_id = t.task_id
  SET t.record_type = b.record_type, t.action_code = b.action_code,
      t.assignee_role_id = b.assignee_role_id, t.assignee_role_name = b.assignee_role_name,
      t.due_time = b.due_time, t.due_soon_time = b.due_soon_time,
      t.deadline_remind_stage = b.deadline_remind_stage, t.remark = b.remark,
      t.update_by = b.update_by, t.update_time = b.update_time;

  SELECT COUNT(*) INTO v_bad FROM bak_qmr_20261021_attachment_instance b
  JOIN sys_workflow_instance i ON i.instance_id = b.instance_id
  WHERE NOT (i.config_snapshot <=> b.config_snapshot)
    OR NOT (i.current_assignee <=> b.current_assignee);
  IF v_bad <> 0 THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '实例回滚核验失败'; END IF;
  COMMIT;
END$$
DELIMITER ;

CALL qmr_attachment_collaboration_rollback();
DROP PROCEDURE qmr_attachment_collaboration_rollback;

-- 复核（应为 0）；备份表先留存，待业务验收后再由 DBA 决定清理。
SELECT COUNT(*) AS config_diff FROM sys_workflow_config c
JOIN bak_qmr_20261021_attachment_config b ON b.config_id = c.config_id
WHERE NOT (c.config_json <=> b.config_json);
SELECT COUNT(*) AS instance_diff FROM sys_workflow_instance i
JOIN bak_qmr_20261021_attachment_instance b ON b.instance_id = i.instance_id
WHERE NOT (i.config_snapshot <=> b.config_snapshot)
   OR NOT (i.current_assignee <=> b.current_assignee);
SELECT COUNT(*) AS task_diff FROM sys_workflow_task t
JOIN bak_qmr_20261021_attachment_task b ON b.task_id = t.task_id
WHERE t.record_type <> b.record_type OR NOT (t.action_code <=> b.action_code);
