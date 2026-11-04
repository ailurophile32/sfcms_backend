-- 质量监装放行 v2 数据重置。
-- 默认只允许在 sfjzcms 执行；开发库演练前先执行：SET @qmr_expected_database = 'sfjzcms_dev';
-- 本脚本先创建独立备份表，再在一个事务内删除旧业务事实、旧快照并重建十节点配置。

SET @qmr_expected_database := COALESCE(@qmr_expected_database, 'sfjzcms');
SELECT DATABASE() AS target_database, @qmr_expected_database AS expected_database;

DROP TEMPORARY TABLE IF EXISTS qmr_migration_guard;
CREATE TEMPORARY TABLE qmr_migration_guard (
  ok tinyint NOT NULL,
  CONSTRAINT chk_qmr_migration_guard CHECK (ok = 1)
);

-- 前置门禁：目标库、唯一配置、源节点和固定备份名必须全部符合预期。
INSERT INTO qmr_migration_guard VALUES (DATABASE() = @qmr_expected_database);
DELETE FROM qmr_migration_guard;
INSERT INTO qmr_migration_guard
SELECT COUNT(*) = 1 FROM sys_workflow_config
WHERE flow_code = 'WF_QMJZ' AND form_key = 2 AND del_flag = '0';
DELETE FROM qmr_migration_guard;
INSERT INTO qmr_migration_guard
SELECT JSON_LENGTH(config_json, '$.nodes') IN (6, 10) FROM sys_workflow_config
WHERE flow_code = 'WF_QMJZ' AND form_key = 2 AND del_flag = '0';
DELETE FROM qmr_migration_guard;
INSERT INTO qmr_migration_guard
SELECT COUNT(*) = 0 FROM information_schema.tables
WHERE table_schema = DATABASE()
  AND table_name IN (
    'bak_qmr_20261021_v2_config', 'bak_qmr_20261021_v2_release',
    'bak_qmr_20261021_v2_instance', 'bak_qmr_20261021_v2_task',
    'bak_qmr_20261021_v2_log', 'bak_qmr_20261021_v2_message',
    'bak_qmr_20261021_v2_message_recipient', 'bak_qmr_20261021_v2_notification',
    'bak_qmr_20261021_v2_snapshot'
  );

SET @qmr_role_logistics := (SELECT role_id FROM sys_role WHERE role_key = 'workflow_logistics_dept' AND status = '0' AND del_flag = '0' LIMIT 1);
SET @qmr_role_specialist := (SELECT role_id FROM sys_role WHERE role_key = 'workflow_supervision_specialist' AND status = '0' AND del_flag = '0' LIMIT 1);
SET @qmr_role_external := (SELECT role_id FROM sys_role WHERE role_key = 'workflow_external_inspection' AND status = '0' AND del_flag = '0' LIMIT 1);
SET @qmr_role_manager := (SELECT role_id FROM sys_role WHERE role_key = 'workflow_project_manager' AND status = '0' AND del_flag = '0' LIMIT 1);
SET @qmr_role_system := (SELECT role_id FROM sys_role WHERE role_key = 'workflow_system' AND status = '0' AND del_flag = '0' LIMIT 1);
SET @qmr_role_logistics_name := (SELECT role_name FROM sys_role WHERE role_id = @qmr_role_logistics);
SET @qmr_role_specialist_name := (SELECT role_name FROM sys_role WHERE role_id = @qmr_role_specialist);
SET @qmr_role_external_name := (SELECT role_name FROM sys_role WHERE role_id = @qmr_role_external);
SET @qmr_role_manager_name := (SELECT role_name FROM sys_role WHERE role_id = @qmr_role_manager);
SET @qmr_role_system_name := (SELECT role_name FROM sys_role WHERE role_id = @qmr_role_system);

DELETE FROM qmr_migration_guard;
INSERT INTO qmr_migration_guard
SELECT COUNT(*) = 5 AND COUNT(DISTINCT role_key) = 5 FROM sys_role
WHERE role_key IN ('workflow_logistics_dept', 'workflow_supervision_specialist',
    'workflow_external_inspection', 'workflow_project_manager', 'workflow_system')
  AND status = '0' AND del_flag = '0';

SET @qmr_release_before := (SELECT COUNT(*) FROM sf_quality_monitor_release);
SET @qmr_instance_before := (SELECT COUNT(*) FROM sys_workflow_instance WHERE form_key = 2);
SET @qmr_task_before := (SELECT COUNT(*) FROM sys_workflow_task t WHERE t.form_key = 2 OR EXISTS (SELECT 1 FROM sys_workflow_instance i WHERE i.instance_id = t.instance_id AND i.form_key = 2));
SET @qmr_log_before := (SELECT COUNT(*) FROM sys_workflow_log l WHERE l.form_key = 2 OR EXISTS (SELECT 1 FROM sys_workflow_instance i WHERE i.instance_id = l.instance_id AND i.form_key = 2));
SET @qmr_message_before := (SELECT COUNT(*) FROM sys_workflow_message m WHERE m.form_key = 2 OR EXISTS (SELECT 1 FROM sys_workflow_instance i WHERE i.instance_id = m.instance_id AND i.form_key = 2));
SET @qmr_recipient_before := (SELECT COUNT(*) FROM sys_workflow_message_recipient r WHERE EXISTS (SELECT 1 FROM sys_workflow_message m WHERE m.message_id = r.message_id AND (m.form_key = 2 OR EXISTS (SELECT 1 FROM sys_workflow_instance i WHERE i.instance_id = m.instance_id AND i.form_key = 2))));
SET @qmr_notification_before := (SELECT COUNT(*) FROM sys_business_notification WHERE form_key = 2);
SET @qmr_snapshot_before := (SELECT COUNT(*) FROM sys_workflow_config_snapshot WHERE flow_code = 'WF_QMJZ' OR form_key = 2);
SET @qmr_other_instance_before := (SELECT COUNT(*) FROM sys_workflow_instance WHERE COALESCE(form_key, -1) <> 2);
SET @qmr_other_snapshot_before := (SELECT COUNT(*) FROM sys_workflow_config_snapshot WHERE flow_code <> 'WF_QMJZ' AND COALESCE(form_key, -1) <> 2);

-- 备份表是本次物理删除的唯一恢复来源；任何同名表存在时上方门禁会阻止覆盖。
CREATE TABLE bak_qmr_20261021_v2_config LIKE sys_workflow_config;
INSERT INTO bak_qmr_20261021_v2_config SELECT * FROM sys_workflow_config WHERE flow_code = 'WF_QMJZ' AND form_key = 2 AND del_flag = '0';
CREATE TABLE bak_qmr_20261021_v2_release LIKE sf_quality_monitor_release;
INSERT INTO bak_qmr_20261021_v2_release SELECT * FROM sf_quality_monitor_release;
CREATE TABLE bak_qmr_20261021_v2_instance LIKE sys_workflow_instance;
INSERT INTO bak_qmr_20261021_v2_instance SELECT * FROM sys_workflow_instance WHERE form_key = 2;
CREATE TABLE bak_qmr_20261021_v2_task LIKE sys_workflow_task;
INSERT INTO bak_qmr_20261021_v2_task SELECT t.* FROM sys_workflow_task t WHERE t.form_key = 2 OR EXISTS (SELECT 1 FROM bak_qmr_20261021_v2_instance i WHERE i.instance_id = t.instance_id);
CREATE TABLE bak_qmr_20261021_v2_log LIKE sys_workflow_log;
INSERT INTO bak_qmr_20261021_v2_log SELECT l.* FROM sys_workflow_log l WHERE l.form_key = 2 OR EXISTS (SELECT 1 FROM bak_qmr_20261021_v2_instance i WHERE i.instance_id = l.instance_id);
CREATE TABLE bak_qmr_20261021_v2_message LIKE sys_workflow_message;
INSERT INTO bak_qmr_20261021_v2_message SELECT m.* FROM sys_workflow_message m WHERE m.form_key = 2 OR EXISTS (SELECT 1 FROM bak_qmr_20261021_v2_instance i WHERE i.instance_id = m.instance_id);
CREATE TABLE bak_qmr_20261021_v2_message_recipient LIKE sys_workflow_message_recipient;
INSERT INTO bak_qmr_20261021_v2_message_recipient SELECT r.* FROM sys_workflow_message_recipient r JOIN bak_qmr_20261021_v2_message m ON m.message_id = r.message_id;
CREATE TABLE bak_qmr_20261021_v2_notification LIKE sys_business_notification;
INSERT INTO bak_qmr_20261021_v2_notification SELECT * FROM sys_business_notification WHERE form_key = 2;
CREATE TABLE bak_qmr_20261021_v2_snapshot LIKE sys_workflow_config_snapshot;
INSERT INTO bak_qmr_20261021_v2_snapshot SELECT * FROM sys_workflow_config_snapshot WHERE flow_code = 'WF_QMJZ' OR form_key = 2;

DELETE FROM qmr_migration_guard;
INSERT INTO qmr_migration_guard
SELECT (SELECT COUNT(*) FROM bak_qmr_20261021_v2_config) = 1
   AND (SELECT COUNT(*) FROM bak_qmr_20261021_v2_release) = @qmr_release_before
   AND (SELECT COUNT(*) FROM bak_qmr_20261021_v2_instance) = @qmr_instance_before
   AND (SELECT COUNT(*) FROM bak_qmr_20261021_v2_task) = @qmr_task_before
   AND (SELECT COUNT(*) FROM bak_qmr_20261021_v2_log) = @qmr_log_before
   AND (SELECT COUNT(*) FROM bak_qmr_20261021_v2_message) = @qmr_message_before
   AND (SELECT COUNT(*) FROM bak_qmr_20261021_v2_message_recipient) = @qmr_recipient_before
   AND (SELECT COUNT(*) FROM bak_qmr_20261021_v2_notification) = @qmr_notification_before
   AND (SELECT COUNT(*) FROM bak_qmr_20261021_v2_snapshot) = @qmr_snapshot_before;

SET @qmr_old_config := (SELECT config_json FROM bak_qmr_20261021_v2_config LIMIT 1);
SET @qmr_node_1 := JSON_EXTRACT(@qmr_old_config, '$.nodes[0]');
SET @qmr_node_2 := JSON_EXTRACT(@qmr_old_config, '$.nodes[1]');
SET @qmr_node_3 := JSON_EXTRACT(@qmr_old_config, '$.nodes[2]');
SET @qmr_node_4 := JSON_EXTRACT(@qmr_old_config, '$.nodes[3]');
SET @qmr_node_5 := JSON_EXTRACT(@qmr_old_config, '$.nodes[4]');

-- 原五节点只改稳定编码、业务区块和语义角色 ID；办理策略、人员与嵌套规则全部沿用现网。
SET @qmr_node_1 := JSON_MERGE_PATCH(@qmr_node_1, JSON_OBJECT('nodeCode','LOGISTICS_START','name','物流发起','role',@qmr_role_logistics_name,'roleId',@qmr_role_logistics,'sectionKeys',JSON_ARRAY('logistics_basic')));
SET @qmr_node_2 := JSON_MERGE_PATCH(@qmr_node_2, JSON_OBJECT('nodeCode','RELEASE_PREPARATION','name','放行准备','role',@qmr_role_specialist_name,'roleId',@qmr_role_specialist,'sectionKeys',JSON_ARRAY('prep_files')));
SET @qmr_node_3 := JSON_MERGE_PATCH(@qmr_node_3, JSON_OBJECT('nodeCode','EXTERNAL_INSPECTION','name','质量放行','role',@qmr_role_external_name,'roleId',@qmr_role_external,'sectionKeys',JSON_ARRAY('external_files')));
SET @qmr_node_4 := JSON_MERGE_PATCH(@qmr_node_4, JSON_OBJECT('nodeCode','PROJECT_MANAGER_APPROVAL','name','项目经理审批','role',@qmr_role_manager_name,'roleId',@qmr_role_manager,'sectionKeys',JSON_ARRAY('approval_parallel')));
SET @qmr_node_5 := JSON_MERGE_PATCH(@qmr_node_5, JSON_OBJECT('nodeCode','SUPERVISION_SPECIALIST_APPROVAL','name','监造专员审批','role',@qmr_role_specialist_name,'roleId',@qmr_role_specialist,'sectionKeys',JSON_ARRAY('monitor_approval')));

SET @qmr_node_3_strategy := JSON_UNQUOTE(JSON_EXTRACT(@qmr_node_3, '$.operatorStrategy'));
SET @qmr_node_4_strategy := JSON_UNQUOTE(JSON_EXTRACT(@qmr_node_4, '$.operatorStrategy'));
SET @qmr_node_3_config_path := CONCAT('$.operatorConfigs.', @qmr_node_3_strategy);
SET @qmr_node_4_config_path := CONCAT('$.operatorConfigs.', @qmr_node_4_strategy);
SET @qmr_node_3_rules_before := JSON_EXTRACT(@qmr_node_3, CONCAT(@qmr_node_3_config_path, '.operatorRules'));
SET @qmr_node_4_rules_before := JSON_EXTRACT(@qmr_node_4, CONCAT(@qmr_node_4_config_path, '.operatorRules'));
SET @qmr_node_3_users_before := JSON_EXTRACT(@qmr_node_3, CONCAT(@qmr_node_3_config_path, '.operatorUserIds'));
SET @qmr_node_4_users_before := JSON_EXTRACT(@qmr_node_4, CONCAT(@qmr_node_4_config_path, '.operatorUserIds'));
SET @qmr_node_3 := IF(JSON_CONTAINS_PATH(@qmr_node_3, 'one', @qmr_node_3_config_path), JSON_SET(@qmr_node_3, CONCAT(@qmr_node_3_config_path,'.role'),@qmr_role_external_name, CONCAT(@qmr_node_3_config_path,'.roleId'),@qmr_role_external), @qmr_node_3);
SET @qmr_node_4 := IF(JSON_CONTAINS_PATH(@qmr_node_4, 'one', @qmr_node_4_config_path), JSON_SET(@qmr_node_4, CONCAT(@qmr_node_4_config_path,'.role'),@qmr_role_manager_name, CONCAT(@qmr_node_4_config_path,'.roleId'),@qmr_role_manager), @qmr_node_4);

-- 四个监装节点只复用对应现网办理策略；业务动作、区块和稳定编码按 v2 固定。
SET @qmr_node_6 := JSON_MERGE_PATCH(@qmr_node_5, JSON_OBJECT('nodeCode','MONITOR_PREPARATION','name','监装准备','type',0,'sectionKeys',JSON_ARRAY('monitor_preparation'),'actions',JSON_ARRAY('submit','withdraw','reject','rollback','transfer','communicate','upload'),'allowReject',true,'deadlineDays',3,'rollbackRule',JSON_OBJECT('range','allPrevious','resubmitMode','normal')));
SET @qmr_node_7 := JSON_MERGE_PATCH(@qmr_node_3, JSON_OBJECT('nodeCode','MONITOR_RETURN','name','监装执行','type',0,'sectionKeys',JSON_ARRAY('monitor_return'),'actions',JSON_ARRAY('submit','withdraw','reject','rollback','transfer','communicate','upload','download'),'allowReject',true,'deadlineDays',5,'rollbackRule',JSON_OBJECT('range','allPrevious','resubmitMode','normal')));
SET @qmr_node_8 := JSON_MERGE_PATCH(@qmr_node_4, JSON_OBJECT('nodeCode','MONITOR_CONFIRMATION','name','监装确认','type',1,'sectionKeys',JSON_ARRAY('monitor_confirmation'),'actions',JSON_ARRAY('submit','withdraw','reject','rollback','communicate','upload'),'allowReject',true,'deadlineDays',3,'rollbackRule',JSON_OBJECT('range','allPrevious','resubmitMode','normal')));
SET @qmr_node_9 := JSON_MERGE_PATCH(@qmr_node_5, JSON_OBJECT('nodeCode','MONITOR_APPROVAL','name','监装审批','type',1,'sectionKeys',JSON_ARRAY('monitor_release_approval'),'actions',JSON_ARRAY('submit','withdraw','reject','rollback','communicate','upload','close'),'allowReject',true,'deadlineDays',3,'rollbackRule',JSON_OBJECT('range','allPrevious','resubmitMode','normal')));
SET @qmr_node_10 := JSON_OBJECT('nodeCode','COMPLETED','name','完成','type',3,'role',@qmr_role_system_name,'roleId',@qmr_role_system,'sectionKeys',JSON_ARRAY(),'actions',JSON_ARRAY(),'allowReject',false,'deadlineDays',0);

SET @qmr_new_config := JSON_OBJECT(
  'sections', JSON_ARRAY(
    JSON_OBJECT('key','logistics_basic','name','物流发起','required',true),
    JSON_OBJECT('key','prep_files','name','放行准备','required',true),
    JSON_OBJECT('key','external_files','name','质量放行','required',true),
    JSON_OBJECT('key','approval_parallel','name','项目经理审批','required',true),
    JSON_OBJECT('key','monitor_approval','name','监造专员审批','required',true),
    JSON_OBJECT('key','monitor_preparation','name','监装准备','required',true),
    JSON_OBJECT('key','monitor_return','name','监装执行','required',true),
    JSON_OBJECT('key','monitor_confirmation','name','监装确认','required',true),
    JSON_OBJECT('key','monitor_release_approval','name','监装审批','required',true)
  ),
  'nodes', JSON_ARRAY(
    JSON_EXTRACT(@qmr_node_1,'$'), JSON_EXTRACT(@qmr_node_2,'$'),
    JSON_EXTRACT(@qmr_node_3,'$'), JSON_EXTRACT(@qmr_node_4,'$'),
    JSON_EXTRACT(@qmr_node_5,'$'), JSON_EXTRACT(@qmr_node_6,'$'),
    JSON_EXTRACT(@qmr_node_7,'$'), JSON_EXTRACT(@qmr_node_8,'$'),
    JSON_EXTRACT(@qmr_node_9,'$'), JSON_EXTRACT(@qmr_node_10,'$')
  ),
  'areaQualityMap', COALESCE(JSON_EXTRACT(@qmr_old_config, '$.areaQualityMap'), JSON_ARRAY())
);

START TRANSACTION;
DELETE r FROM sys_workflow_message_recipient r JOIN bak_qmr_20261021_v2_message_recipient b ON b.recipient_id = r.recipient_id;
DELETE m FROM sys_workflow_message m JOIN bak_qmr_20261021_v2_message b ON b.message_id = m.message_id;
DELETE t FROM sys_workflow_task t JOIN bak_qmr_20261021_v2_task b ON b.task_id = t.task_id;
DELETE l FROM sys_workflow_log l JOIN bak_qmr_20261021_v2_log b ON b.log_id = l.log_id;
DELETE n FROM sys_business_notification n JOIN bak_qmr_20261021_v2_notification b ON b.notification_id = n.notification_id;
DELETE i FROM sys_workflow_instance i JOIN bak_qmr_20261021_v2_instance b ON b.instance_id = i.instance_id;
DELETE s FROM sys_workflow_config_snapshot s JOIN bak_qmr_20261021_v2_snapshot b ON b.snapshot_id = s.snapshot_id;
DELETE FROM sf_quality_monitor_release;

UPDATE sys_workflow_config
SET version = 'v2.0', config_json = @qmr_new_config, config_fingerprint = NULL,
    update_by = 'admin', update_time = NOW(),
    remark = '质量放行五节点固定执行；开启监装时执行四个监装节点；最后为完成节点'
WHERE flow_code = 'WF_QMJZ' AND form_key = 2 AND del_flag = '0';
SET @qmr_config_updated := ROW_COUNT();

-- 事务内后置门禁：失败时连接关闭或显式 ROLLBACK，不会留下半套业务数据。
DELETE FROM qmr_migration_guard;
INSERT INTO qmr_migration_guard
SELECT @qmr_config_updated = 1
   AND (SELECT COUNT(*) FROM sf_quality_monitor_release) = 0
   AND (SELECT COUNT(*) FROM sys_workflow_instance WHERE form_key = 2) = 0
   AND (SELECT COUNT(*) FROM sys_workflow_task WHERE form_key = 2) = 0
   AND (SELECT COUNT(*) FROM sys_workflow_log WHERE form_key = 2) = 0
   AND (SELECT COUNT(*) FROM sys_workflow_message WHERE form_key = 2) = 0
   AND (SELECT COUNT(*) FROM sys_business_notification WHERE form_key = 2) = 0
   AND (SELECT COUNT(*) FROM sys_workflow_config_snapshot WHERE flow_code = 'WF_QMJZ' OR form_key = 2) = 0
   AND (SELECT COUNT(*) FROM sys_workflow_instance WHERE COALESCE(form_key, -1) <> 2) = @qmr_other_instance_before
   AND (SELECT COUNT(*) FROM sys_workflow_config_snapshot WHERE flow_code <> 'WF_QMJZ' AND COALESCE(form_key, -1) <> 2) = @qmr_other_snapshot_before;

DELETE FROM qmr_migration_guard;
INSERT INTO qmr_migration_guard
SELECT JSON_LENGTH(config_json, '$.nodes') = 10
   AND JSON_UNQUOTE(JSON_EXTRACT(config_json, '$.nodes[6].name')) = '监装执行'
   AND JSON_UNQUOTE(JSON_EXTRACT(config_json, '$.nodes[6].nodeCode')) = 'MONITOR_RETURN'
FROM sys_workflow_config WHERE flow_code = 'WF_QMJZ' AND form_key = 2 AND del_flag = '0';

-- 节点、配置和嵌套规则中的每个角色引用都必须指向启用角色，且名称与 ID 一致。
DELETE FROM qmr_migration_guard;
INSERT INTO qmr_migration_guard
SELECT COUNT(*) = 0
FROM (
  SELECT n.role_name, n.role_id FROM sys_workflow_config c
  JOIN JSON_TABLE(c.config_json, '$.nodes[*]' COLUMNS(role_name varchar(100) PATH '$.role' NULL ON EMPTY, role_id bigint PATH '$.roleId' NULL ON EMPTY)) n
  WHERE c.flow_code = 'WF_QMJZ' AND c.form_key = 2 AND c.del_flag = '0'
  UNION ALL
  SELECT oc.role_name, oc.role_id FROM sys_workflow_config c
  JOIN JSON_TABLE(c.config_json, '$.nodes[*].operatorConfigs.*' COLUMNS(role_name varchar(100) PATH '$.role' NULL ON EMPTY, role_id bigint PATH '$.roleId' NULL ON EMPTY)) oc
  WHERE c.flow_code = 'WF_QMJZ' AND c.form_key = 2 AND c.del_flag = '0' AND COALESCE(oc.role_name, '') <> ''
  UNION ALL
  SELECT rule_ref.role_name, rule_ref.role_id FROM sys_workflow_config c
  JOIN JSON_TABLE(c.config_json, '$.nodes[*].operatorConfigs.*.operatorRules[*]' COLUMNS(role_name varchar(100) PATH '$.role' NULL ON EMPTY, role_id bigint PATH '$.roleId' NULL ON EMPTY)) rule_ref
  WHERE c.flow_code = 'WF_QMJZ' AND c.form_key = 2 AND c.del_flag = '0' AND COALESCE(rule_ref.role_name, '') <> ''
) refs
LEFT JOIN sys_role r ON r.role_id = refs.role_id AND r.status = '0' AND r.del_flag = '0'
WHERE refs.role_id IS NULL OR r.role_id IS NULL OR refs.role_name <> r.role_name;

-- 所有显式办理人必须仍为可用用户；角色/部门只作为现网配置筛选，不改 sys_user_role。
DELETE FROM qmr_migration_guard;
INSERT INTO qmr_migration_guard
SELECT COUNT(*) = 0
FROM (
  SELECT ids.user_id FROM sys_workflow_config c
  JOIN JSON_TABLE(c.config_json, '$.nodes[*].operatorConfigs.*.operatorUserIds[*]' COLUMNS(user_id bigint PATH '$')) ids
  WHERE c.flow_code = 'WF_QMJZ' AND c.form_key = 2 AND c.del_flag = '0'
  UNION ALL
  SELECT ids.user_id FROM sys_workflow_config c
  JOIN JSON_TABLE(c.config_json, '$.nodes[*].operatorConfigs.*.operatorRules[*].staffIds[*]' COLUMNS(user_id bigint PATH '$')) ids
  WHERE c.flow_code = 'WF_QMJZ' AND c.form_key = 2 AND c.del_flag = '0'
) refs
LEFT JOIN sys_user u ON u.user_id = refs.user_id AND u.status = '0' AND u.del_flag = '0' AND u.active_flag = 'Y'
WHERE u.user_id IS NULL;

-- 新监装执行/确认节点的嵌套规则和显式人员必须与来源节点完全相同。
SET @qmr_saved_config := (SELECT config_json FROM sys_workflow_config WHERE flow_code = 'WF_QMJZ' AND form_key = 2 AND del_flag = '0');
DELETE FROM qmr_migration_guard;
INSERT INTO qmr_migration_guard
SELECT JSON_UNQUOTE(JSON_EXTRACT(@qmr_saved_config, '$.nodes[6].operatorStrategy')) = @qmr_node_3_strategy
   AND JSON_UNQUOTE(JSON_EXTRACT(@qmr_saved_config, '$.nodes[7].operatorStrategy')) = @qmr_node_4_strategy
   AND JSON_EXTRACT(@qmr_saved_config, CONCAT('$.nodes[6].operatorConfigs.', @qmr_node_3_strategy, '.operatorRules')) <=> JSON_EXTRACT(@qmr_node_3_rules_before, '$')
   AND JSON_EXTRACT(@qmr_saved_config, CONCAT('$.nodes[7].operatorConfigs.', @qmr_node_4_strategy, '.operatorRules')) <=> JSON_EXTRACT(@qmr_node_4_rules_before, '$')
   AND JSON_EXTRACT(@qmr_saved_config, CONCAT('$.nodes[6].operatorConfigs.', @qmr_node_3_strategy, '.operatorUserIds')) <=> JSON_EXTRACT(@qmr_node_3_users_before, '$')
   AND JSON_EXTRACT(@qmr_saved_config, CONCAT('$.nodes[7].operatorConfigs.', @qmr_node_4_strategy, '.operatorUserIds')) <=> JSON_EXTRACT(@qmr_node_4_users_before, '$');

COMMIT;

ALTER TABLE sf_quality_monitor_release MODIFY COLUMN stage tinyint NOT NULL DEFAULT 1
  COMMENT '业务阶段：1物流发起 2放行准备 3质量放行 4项目经理审批 5监造专员审批 6监装准备 7监装执行 8监装确认 9监装审批 10完成';

SELECT @qmr_release_before AS backed_up_release_count, @qmr_instance_before AS backed_up_instance_count,
       @qmr_task_before AS backed_up_task_count, @qmr_log_before AS backed_up_log_count,
       @qmr_snapshot_before AS backed_up_snapshot_count;
SELECT config_id, version, status, manager_user_id, JSON_LENGTH(config_json, '$.nodes') AS node_count, config_fingerprint
FROM sys_workflow_config WHERE flow_code = 'WF_QMJZ' AND form_key = 2 AND del_flag = '0';
DROP TEMPORARY TABLE qmr_migration_guard;

-- 回滚（仅在迁移后尚未产生任何新质量监装放行数据或新快照时手工执行）：
-- START TRANSACTION;
-- CREATE TEMPORARY TABLE qmr_restore_guard (
--   ok tinyint NOT NULL,
--   CONSTRAINT chk_qmr_restore_guard CHECK (ok = 1)
-- );
-- INSERT INTO qmr_restore_guard
-- SELECT (SELECT COUNT(*) FROM sf_quality_monitor_release) = 0
--    AND (SELECT COUNT(*) FROM sys_workflow_instance WHERE form_key = 2) = 0
--    AND (SELECT COUNT(*) FROM sys_workflow_task WHERE form_key = 2) = 0
--    AND (SELECT COUNT(*) FROM sys_workflow_log WHERE form_key = 2) = 0
--    AND (SELECT COUNT(*) FROM sys_workflow_message WHERE form_key = 2) = 0
--    AND (SELECT COUNT(*) FROM sys_business_notification WHERE form_key = 2) = 0
--    AND (SELECT COUNT(*) FROM sys_workflow_config_snapshot WHERE flow_code = 'WF_QMJZ' OR form_key = 2) = 0;
-- 上述 INSERT 只要发现迁移后的新数据就会违反 CHECK 并拒绝回滚。
-- DELETE FROM sys_workflow_config WHERE flow_code = 'WF_QMJZ' AND form_key = 2 AND del_flag = '0';
-- INSERT INTO sys_workflow_config SELECT * FROM bak_qmr_20261021_v2_config;
-- INSERT INTO sf_quality_monitor_release SELECT * FROM bak_qmr_20261021_v2_release;
-- INSERT INTO sys_workflow_instance SELECT * FROM bak_qmr_20261021_v2_instance;
-- INSERT INTO sys_workflow_task SELECT * FROM bak_qmr_20261021_v2_task;
-- INSERT INTO sys_workflow_log SELECT * FROM bak_qmr_20261021_v2_log;
-- INSERT INTO sys_workflow_message SELECT * FROM bak_qmr_20261021_v2_message;
-- INSERT INTO sys_workflow_message_recipient SELECT * FROM bak_qmr_20261021_v2_message_recipient;
-- INSERT INTO sys_business_notification SELECT * FROM bak_qmr_20261021_v2_notification;
-- INSERT INTO sys_workflow_config_snapshot SELECT * FROM bak_qmr_20261021_v2_snapshot;
-- DROP TEMPORARY TABLE qmr_restore_guard;
-- COMMIT;
-- ALTER TABLE sf_quality_monitor_release MODIFY COLUMN stage tinyint NOT NULL DEFAULT 1
--   COMMENT '业务阶段：1物流发起 2放行准备 3质量放行 4项目经理审批 5监造专员审批 6监装准备 7监装执行 8监装确认 9完成';
