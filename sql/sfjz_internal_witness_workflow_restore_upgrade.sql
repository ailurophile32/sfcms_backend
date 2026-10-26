-- 厂内见证计划恢复三节点流程：提交 -> 待发通知单 -> 完成。
-- 只更新可编辑配置并新增发布快照；不修改业务存量状态和实例冻结快照。

CREATE TABLE IF NOT EXISTS bak_iwp_flow_restore_20261021_config LIKE sys_workflow_config;
INSERT INTO bak_iwp_flow_restore_20261021_config
SELECT c.*
FROM sys_workflow_config c
WHERE (c.form_key = 5 OR c.flow_code = 'WF_JZJH')
  AND NOT EXISTS (
    SELECT 1 FROM bak_iwp_flow_restore_20261021_config b WHERE b.config_id = c.config_id
  );

SET @iwp_config_id := (
  SELECT config_id FROM sys_workflow_config
  WHERE del_flag = '0' AND (form_key = 5 OR flow_code = 'WF_JZJH')
  ORDER BY config_id DESC LIMIT 1
);
SET @iwp_latest_snapshot_id := (
  SELECT snapshot_id FROM sys_workflow_config_snapshot
  WHERE del_flag = '0' AND (form_key = 5 OR flow_code = 'WF_JZJH')
  ORDER BY snapshot_id DESC LIMIT 1
);
SET @iwp_old_config := (
  SELECT config_json FROM sys_workflow_config WHERE config_id = @iwp_config_id
);
SET @iwp_old_snapshot := (
  SELECT config_snapshot FROM sys_workflow_config_snapshot WHERE snapshot_id = @iwp_latest_snapshot_id
);

-- 仅接受截图所示标准四节点或已经迁移完成的三节点，避免误删现场自定义节点。
SET @iwp_config_ready := JSON_VALID(@iwp_old_config)
  AND JSON_LENGTH(@iwp_old_config, '$.nodes') = 4
  AND JSON_SEARCH(@iwp_old_config, 'one', 'area_confirm', NULL, '$.nodes[1].sectionKeys[*]') IS NOT NULL
  AND JSON_SEARCH(@iwp_old_config, 'one', 'notice_ready', NULL, '$.nodes[2].sectionKeys[*]') IS NOT NULL;
SET @iwp_config_done := JSON_VALID(@iwp_old_config)
  AND JSON_LENGTH(@iwp_old_config, '$.nodes') = 3
  AND JSON_SEARCH(@iwp_old_config, 'one', 'notice_ready', NULL, '$.nodes[1].sectionKeys[*]') IS NOT NULL;
SET @iwp_new_config := IF(@iwp_config_ready,
  JSON_SET(@iwp_old_config,
    '$.sections', JSON_ARRAY(
      JSON_EXTRACT(@iwp_old_config, '$.sections[0]'),
      JSON_EXTRACT(@iwp_old_config, '$.sections[2]')
    ),
    '$.nodes', JSON_ARRAY(
      JSON_EXTRACT(@iwp_old_config, '$.nodes[0]'),
      JSON_SET(JSON_EXTRACT(@iwp_old_config, '$.nodes[2]'),
        '$.nodeCode', 'NOTICE_READY',
        '$.actions', JSON_ARRAY('submit','reject','rollback','transfer','cc','communicate','generateNotice'),
        '$.rollbackRule', JSON_OBJECT('range','allPrevious','resubmitMode','normal')
      ),
      JSON_SET(JSON_EXTRACT(@iwp_old_config, '$.nodes[3]'), '$.nodeCode', 'COMPLETED')
    ),
    '$.areaQualityMap', JSON_ARRAY()
  ), @iwp_old_config);

SET @iwp_snapshot_ready := JSON_VALID(@iwp_old_snapshot)
  AND JSON_LENGTH(@iwp_old_snapshot, '$.nodes') = 4
  AND JSON_SEARCH(@iwp_old_snapshot, 'one', 'area_confirm', NULL, '$.nodes[1].sectionKeys[*]') IS NOT NULL
  AND JSON_SEARCH(@iwp_old_snapshot, 'one', 'notice_ready', NULL, '$.nodes[2].sectionKeys[*]') IS NOT NULL;
SET @iwp_snapshot_done := JSON_VALID(@iwp_old_snapshot)
  AND JSON_LENGTH(@iwp_old_snapshot, '$.nodes') = 3
  AND JSON_SEARCH(@iwp_old_snapshot, 'one', 'notice_ready', NULL, '$.nodes[1].sectionKeys[*]') IS NOT NULL;
SET @iwp_new_snapshot := IF(@iwp_snapshot_ready,
  JSON_SET(@iwp_old_snapshot,
    '$.sections', JSON_ARRAY(
      JSON_EXTRACT(@iwp_old_snapshot, '$.sections[0]'),
      JSON_EXTRACT(@iwp_old_snapshot, '$.sections[2]')
    ),
    '$.nodes', JSON_ARRAY(
      JSON_EXTRACT(@iwp_old_snapshot, '$.nodes[0]'),
      JSON_SET(JSON_EXTRACT(@iwp_old_snapshot, '$.nodes[2]'),
        '$.nodeCode', 'NOTICE_READY',
        '$.actions', JSON_ARRAY('submit','reject','rollback','transfer','cc','communicate','generateNotice'),
        '$.rollbackRule', JSON_OBJECT('range','allPrevious','resubmitMode','normal')
      ),
      JSON_SET(JSON_EXTRACT(@iwp_old_snapshot, '$.nodes[3]'), '$.nodeCode', 'COMPLETED')
    ),
    '$.areaQualityMap', JSON_ARRAY()
  ), @iwp_old_snapshot);

DROP PROCEDURE IF EXISTS sp_iwp_restore_three_node_flow;
DELIMITER $$
CREATE PROCEDURE sp_iwp_restore_three_node_flow()
BEGIN
  IF @iwp_config_id IS NULL OR NOT (@iwp_config_ready OR @iwp_config_done) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '厂内见证计划流程配置不是标准四节点或已迁移三节点，已停止迁移';
  END IF;
  IF @iwp_latest_snapshot_id IS NULL OR NOT (@iwp_snapshot_ready OR @iwp_snapshot_done) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '厂内见证计划最新发布快照不是标准四节点或已迁移三节点，已停止迁移';
  END IF;

  IF @iwp_config_ready THEN
    UPDATE sys_workflow_config
    SET flow_name = '厂内见证计划下达流', version = 'v1.23',
        config_json = @iwp_new_config, config_fingerprint = NULL,
        update_by = 'migration', update_time = NOW(),
        remark = '提交下达 -> 待发通知单 -> 完成；历史实例快照保持不变'
    WHERE config_id = @iwp_config_id;
  END IF;
  UPDATE sys_workflow_config
  SET flow_name = '厂内见证计划下达流', version = 'v1.23',
      update_by = 'migration', update_time = NOW()
  WHERE config_id = @iwp_config_id;

  IF (@iwp_snapshot_ready OR @iwp_snapshot_done) AND NOT EXISTS (
    SELECT 1 FROM sys_workflow_config_snapshot
    WHERE config_id = @iwp_config_id AND version = 'v1.23'
  ) THEN
    INSERT INTO sys_workflow_config_snapshot(
      config_id, flow_code, flow_name, form_type, form_key, version,
      manager_user_id, manager_user_name, config_fingerprint, config_snapshot,
      del_flag, create_by, create_time, remark
    )
    SELECT @iwp_config_id, flow_code, '厂内见证计划下达流', form_type, 5,
      'v1.23', manager_user_id, manager_user_name,
      NULL, @iwp_new_snapshot, '0', 'migration', NOW(),
      '提交下达 -> 待发通知单 -> 完成；由迁移新增，历史实例不修改'
    FROM sys_workflow_config_snapshot
    WHERE snapshot_id = @iwp_latest_snapshot_id;
  END IF;
END$$
DELIMITER ;
CALL sp_iwp_restore_three_node_flow();
DROP PROCEDURE IF EXISTS sp_iwp_restore_three_node_flow;

ALTER TABLE sf_internal_witness_plan
  MODIFY COLUMN plan_status tinyint unsigned NOT NULL DEFAULT 0
  COMMENT '计划状态（0待下达 1历史确认节点〔仅旧实例〕 2待发通知单 3待执行 4执行中 5见证通知已完成 6历史已取消〔兼容隐藏〕 7手工关闭）';

SELECT config_id, flow_code, flow_name, version,
       JSON_LENGTH(config_json, '$.nodes') AS node_count
FROM sys_workflow_config
WHERE config_id = @iwp_config_id;
SELECT snapshot_id, config_id, flow_name, version,
       JSON_LENGTH(config_snapshot, '$.nodes') AS node_count
FROM sys_workflow_config_snapshot
WHERE config_id = @iwp_config_id AND del_flag = '0'
ORDER BY snapshot_id DESC LIMIT 2;
