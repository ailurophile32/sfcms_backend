-- ============================================================================
-- 通知与预警规则配置数据库升级脚本
--
-- 执行顺序：数据库升级 -> 发布后端 -> 发布前端 -> 登录后刷新动态菜单。
-- 前置条件：基础库及 sql/quartz.sql 已初始化，QRTZ_* 表继续复用，本脚本不重复创建。
-- 脚本范围：5张通知表、sys_workflow_task增量字段与索引、待办版本触发器、
--           9条默认规则、通知设置菜单以及修改/恢复默认按钮权限。
-- 可重复执行：建表、加列、加索引、规则、菜单和按钮均做幂等处理。
-- 注意：本脚本不批量修改 sys_role_menu，非超级管理员请在角色管理中按需授权。
-- ============================================================================

-- 1. 通知规则、接收人、业务通知、用户版本和存量校准任务

CREATE TABLE IF NOT EXISTS sys_notification_rule (
  rule_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '规则ID',
  rule_code VARCHAR(64) NOT NULL COMMENT '稳定规则编码',
  rule_name VARCHAR(100) NOT NULL COMMENT '规则名称',
  rule_type TINYINT UNSIGNED NOT NULL DEFAULT 1 COMMENT '0待办 1通知 2预警',
  enabled_flag TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '0停用 1启用',
  advance_days SMALLINT UNSIGNED DEFAULT NULL COMMENT '通用提前天数',
  send_time TIME DEFAULT NULL COMMENT '通知时间',
  nuclear_days SMALLINT UNSIGNED DEFAULT NULL COMMENT '核电类提前自然日',
  conventional_days SMALLINT UNSIGNED DEFAULT NULL COMMENT '常规类提前自然日',
  version INT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
  create_by VARCHAR(64) NOT NULL DEFAULT '',
  create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
  update_by VARCHAR(64) NOT NULL DEFAULT '',
  update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  remark VARCHAR(500) DEFAULT NULL,
  PRIMARY KEY (rule_id),
  UNIQUE KEY uk_notification_rule_code (rule_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='通知预警规则配置';
-- 历史版本曾使用 day_mode 区分日期口径；当前系统统一自然日，升级时移除该冗余列。
SET @notification_rule_day_mode_drop_sql := IF(
  EXISTS (SELECT 1 FROM information_schema.columns
          WHERE table_schema = DATABASE() AND table_name = 'sys_notification_rule' AND column_name = 'day_mode'),
  'ALTER TABLE sys_notification_rule DROP COLUMN day_mode',
  'SELECT 1'
);
PREPARE notification_rule_day_mode_drop_stmt FROM @notification_rule_day_mode_drop_sql;
EXECUTE notification_rule_day_mode_drop_stmt;
DEALLOCATE PREPARE notification_rule_day_mode_drop_stmt;

CREATE TABLE IF NOT EXISTS sys_notification_rule_recipient (
  recipient_id BIGINT NOT NULL AUTO_INCREMENT,
  rule_id BIGINT NOT NULL,
  user_id BIGINT NOT NULL,
  user_name_snapshot VARCHAR(100) NOT NULL,
  active_flag TINYINT UNSIGNED NOT NULL DEFAULT 1,
  create_by VARCHAR(64) NOT NULL DEFAULT '',
  create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
  update_by VARCHAR(64) NOT NULL DEFAULT '',
  update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  remark VARCHAR(500) DEFAULT NULL,
  PRIMARY KEY (recipient_id),
  UNIQUE KEY uk_notification_rule_recipient (rule_id, user_id),
  KEY idx_notification_recipient_user (user_id, active_flag)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='通知规则固定接收人';

CREATE TABLE IF NOT EXISTS sys_business_notification (
  notification_id BIGINT NOT NULL AUTO_INCREMENT,
  rule_code VARCHAR(64) NOT NULL,
  business_type VARCHAR(64) NOT NULL,
  business_id BIGINT NOT NULL,
  business_key VARCHAR(128) NOT NULL,
  form_key INT DEFAULT NULL,
  recipient_user_id BIGINT NOT NULL,
  recipient_name_snapshot VARCHAR(100) NOT NULL DEFAULT '',
  title VARCHAR(200) NOT NULL,
  content VARCHAR(500) NOT NULL,
  priority TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '0普通 1临期 2预警 3逾期',
  payload_json JSON DEFAULT NULL,
  trigger_time DATETIME NOT NULL,
  notification_status TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '0待触发 1有效 2已解决 3已取消',
  close_reason VARCHAR(200) DEFAULT NULL,
  active_time DATETIME DEFAULT NULL,
  close_time DATETIME DEFAULT NULL,
  read_status TINYINT UNSIGNED NOT NULL DEFAULT 0,
  read_time DATETIME DEFAULT NULL,
  revision INT UNSIGNED NOT NULL DEFAULT 0,
  create_by VARCHAR(64) NOT NULL DEFAULT '',
  create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
  update_by VARCHAR(64) NOT NULL DEFAULT '',
  update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  remark VARCHAR(500) DEFAULT NULL,
  PRIMARY KEY (notification_id),
  UNIQUE KEY uk_business_notification (rule_code, business_key, recipient_user_id),
  KEY idx_business_notification_dispatch (notification_status, trigger_time, notification_id),
  KEY idx_business_notification_user (recipient_user_id, notification_status, read_status, active_time),
  KEY idx_business_notification_source (business_type, business_id, rule_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='业务通知当前状态与历史';

CREATE TABLE IF NOT EXISTS sys_notification_user_state (
  user_id BIGINT NOT NULL,
  content_version BIGINT UNSIGNED NOT NULL DEFAULT 0,
  attention_version BIGINT UNSIGNED NOT NULL DEFAULT 0,
  dismissed_attention_version BIGINT UNSIGNED NOT NULL DEFAULT 0,
  dismissed_level TINYINT UNSIGNED NOT NULL DEFAULT 0,
  dismissed_time DATETIME DEFAULT NULL,
  create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
  update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户通知版本与公告关闭状态';

CREATE TABLE IF NOT EXISTS sys_notification_sync_job (
  sync_job_id BIGINT NOT NULL AUTO_INCREMENT,
  job_type VARCHAR(32) NOT NULL,
  rule_version INT UNSIGNED NOT NULL DEFAULT 0,
  job_status TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '0待处理 1处理中 2完成 3失败',
  total_count INT UNSIGNED NOT NULL DEFAULT 0,
  processed_count INT UNSIGNED NOT NULL DEFAULT 0,
  failure_message VARCHAR(1000) DEFAULT NULL,
  retry_count SMALLINT UNSIGNED NOT NULL DEFAULT 0,
  started_time DATETIME DEFAULT NULL,
  finished_time DATETIME DEFAULT NULL,
  create_by VARCHAR(64) NOT NULL DEFAULT '',
  create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
  update_by VARCHAR(64) NOT NULL DEFAULT '',
  update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (sync_job_id),
  KEY idx_notification_sync_status (job_status, create_time, sync_job_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='通知存量校准任务';

INSERT IGNORE INTO sys_notification_rule
  (rule_code, rule_name, rule_type, enabled_flag, advance_days, send_time, nuclear_days, conventional_days, remark)
VALUES
  ('TODO_DUE_SOON', '待办临期提醒', 0, 1, 2, NULL, NULL, NULL, '流程待办按节点办理时限自然日提醒'),
  ('RCA_ANALYSIS_FILL_TIMEOUT', 'RCA原因分析填写时限', 0, 1, 7, NULL, NULL, NULL, 'RCA原因分析协填邀请按自然日计算填写时限'),
  ('RCA_MEASURE_FILL_TIMEOUT', 'RCA纠正措施填写时限', 0, 1, 14, NULL, NULL, NULL, 'RCA纠正措施协填邀请按自然日计算填写时限'),
  ('WITNESS_ADVANCE_INTERNAL', '厂内见证计划提前通知', 1, 1, NULL, '08:00:00', NULL, NULL, '按提前通知日期当天通知时间发送'),
  ('IWP_AREA_CONFIRM_LEAD', '工区确认待办提前量', 0, 0, 0, NULL, NULL, NULL, '历史规则，厂内见证计划不再使用工区确认节点'),
  ('IWP_JOB_AGGREGATE', '工号聚合下达消息', 1, 0, NULL, NULL, NULL, NULL, '已停用，每条见证计划分别通知'),
  ('IWP_SATISFACTION_SURVEY', '客户满意度调查提醒', 1, 1, NULL, NULL, NULL, NULL, '同工号全部厂内见证点手工关闭后通知当前监造协议负责人'),
  ('AGREEMENT_UNSIGNED', '监造协议未签订提醒', 2, 0, NULL, NULL, NULL, NULL, '固定人员接收'),
  ('DQT_UPLOAD', '电气通上传提醒', 1, 0, NULL, NULL, NULL, NULL, '固定人员接收'),
  ('IWP_UNLINKED_NOTICE', '未关联通知单预警', 2, 1, NULL, NULL, 3, 1, '核电与常规项目分别配置');

UPDATE sys_notification_rule
SET remark = '同工号全部厂内见证点手工关闭后通知当前监造协议负责人'
WHERE rule_code = 'IWP_SATISFACTION_SURVEY';

-- 已有环境停用供方按计划提醒并永久停用工号聚合，保留其它管理员配置。
UPDATE sys_notification_rule
SET enabled_flag = 0, remark = '已停用，供方见证计划不再按提前通知日期推送提醒', update_time = NOW()
WHERE rule_code = 'WITNESS_ADVANCE_SUPPLIER';
UPDATE sys_notification_rule
SET remark = '流程待办按节点办理时限自然日提醒', update_time = NOW()
WHERE rule_code = 'TODO_DUE_SOON';
UPDATE sys_notification_rule
SET enabled_flag = 0, remark = '已停用，每条见证计划分别通知', update_time = NOW()
WHERE rule_code = 'IWP_JOB_AGGREGATE';
UPDATE sys_notification_rule
SET enabled_flag = 0, remark = '历史规则，厂内见证计划不再使用工区确认节点', update_time = NOW()
WHERE rule_code = 'IWP_AREA_CONFIRM_LEAD';

UPDATE sys_business_notification
SET notification_status = 3,
    close_reason = '供方提前通知规则已停用',
    close_time = NOW(),
    update_time = NOW()
WHERE rule_code = 'WITNESS_ADVANCE_SUPPLIER'
  AND notification_status IN (0, 1);

UPDATE sys_business_notification
SET notification_status = 3,
    close_reason = '流程待办临期已改由任务字段计算',
    close_time = NOW(),
    update_time = NOW()
WHERE rule_code = 'TODO_DUE_SOON'
  AND business_type IN ('INTERNAL_WITNESS_PLAN', 'SUPPLIER_WITNESS_PLAN')
  AND notification_status IN (0, 1);

INSERT INTO sys_notification_sync_job
  (job_type, rule_version, job_status, total_count, processed_count, retry_count,
   create_by, create_time, update_by, update_time)
SELECT 'RULE_RECONCILE', COALESCE(MAX(version), 0), 0, 0, 0, 0,
       'upgrade', NOW(), 'upgrade', NOW()
FROM sys_notification_rule
WHERE NOT EXISTS (
  SELECT 1 FROM sys_notification_sync_job
  WHERE job_type = 'RULE_RECONCILE' AND job_status IN (0, 1)
);

-- 2. 工作流待办增加延迟激活状态、临期阶段和到期扫描索引
SET @task_due_time_comment_sql := IF(
  EXISTS (SELECT 1 FROM information_schema.COLUMNS
          WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_workflow_task' AND COLUMN_NAME = 'due_time'),
  'ALTER TABLE sys_workflow_task MODIFY COLUMN due_time DATETIME DEFAULT NULL COMMENT ''逾期开始时间，按待办发出时间和节点办理时限派生''',
  'SELECT 1'
);
PREPARE task_due_time_comment_stmt FROM @task_due_time_comment_sql;
EXECUTE task_due_time_comment_stmt;
DEALLOCATE PREPARE task_due_time_comment_stmt;

SET @task_notify_status_exists := (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_workflow_task' AND COLUMN_NAME = 'notify_status'
);
SET @task_notify_status_sql := IF(@task_notify_status_exists = 0,
  'ALTER TABLE sys_workflow_task ADD COLUMN notify_status TINYINT UNSIGNED NOT NULL DEFAULT 1 COMMENT ''0待激活 1已激活'' AFTER notify_time',
  'SELECT 1');
PREPARE task_notify_status_stmt FROM @task_notify_status_sql;
EXECUTE task_notify_status_stmt;
DEALLOCATE PREPARE task_notify_status_stmt;

SET @task_due_soon_time_exists := (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_workflow_task' AND COLUMN_NAME = 'due_soon_time'
);
SET @task_due_soon_time_sql := IF(@task_due_soon_time_exists = 0,
  'ALTER TABLE sys_workflow_task ADD COLUMN due_soon_time DATETIME DEFAULT NULL COMMENT ''临期开始时间，按待办发出时间、节点办理时限和临期提前天数派生'' AFTER due_time',
  'SELECT 1');
PREPARE task_due_soon_time_stmt FROM @task_due_soon_time_sql;
EXECUTE task_due_soon_time_stmt;
DEALLOCATE PREPARE task_due_soon_time_stmt;

SET @task_remind_stage_exists := (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_workflow_task' AND COLUMN_NAME = 'deadline_remind_stage'
);
SET @task_remind_stage_sql := IF(@task_remind_stage_exists = 0,
  'ALTER TABLE sys_workflow_task ADD COLUMN deadline_remind_stage TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT ''0未临期 1临期 2逾期'' AFTER due_soon_time',
  'SELECT 1');
PREPARE task_remind_stage_stmt FROM @task_remind_stage_sql;
EXECUTE task_remind_stage_stmt;
DEALLOCATE PREPARE task_remind_stage_stmt;

SET @task_notify_index_exists := (
  SELECT COUNT(*) FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_workflow_task' AND INDEX_NAME = 'idx_workflow_task_notify_due'
);
SET @task_notify_index_sql := IF(@task_notify_index_exists = 0,
  'ALTER TABLE sys_workflow_task ADD INDEX idx_workflow_task_notify_due (notify_status, task_status, notify_time, task_id)',
  'SELECT 1');
PREPARE task_notify_index_stmt FROM @task_notify_index_sql;
EXECUTE task_notify_index_stmt;
DEALLOCATE PREPARE task_notify_index_stmt;

SET @task_user_deadline_index_exists := (
  SELECT COUNT(*) FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_workflow_task' AND INDEX_NAME = 'idx_workflow_task_user_deadline'
);
SET @task_user_deadline_index_sql := IF(@task_user_deadline_index_exists = 0,
  'ALTER TABLE sys_workflow_task ADD INDEX idx_workflow_task_user_deadline (assignee_user_id, record_type, del_flag, task_status, notify_status, deadline_remind_stage, due_soon_time, due_time, task_id)',
  'SELECT 1');
PREPARE task_user_deadline_index_stmt FROM @task_user_deadline_index_sql;
EXECUTE task_user_deadline_index_stmt;
DEALLOCATE PREPARE task_user_deadline_index_stmt;

SET @task_refresh_due_soon_index_exists := (
  SELECT COUNT(*) FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_workflow_task' AND INDEX_NAME = 'idx_workflow_task_refresh_due_soon'
);
SET @task_refresh_due_soon_index_sql := IF(@task_refresh_due_soon_index_exists = 0,
  'ALTER TABLE sys_workflow_task ADD INDEX idx_workflow_task_refresh_due_soon (notify_status, task_status, record_type, del_flag, due_soon_time, due_time, task_id)',
  'SELECT 1');
PREPARE task_refresh_due_soon_index_stmt FROM @task_refresh_due_soon_index_sql;
EXECUTE task_refresh_due_soon_index_stmt;
DEALLOCATE PREPARE task_refresh_due_soon_index_stmt;

SET @task_refresh_due_index_exists := (
  SELECT COUNT(*) FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_workflow_task' AND INDEX_NAME = 'idx_workflow_task_refresh_due'
);
SET @task_refresh_due_index_sql := IF(@task_refresh_due_index_exists = 0,
  'ALTER TABLE sys_workflow_task ADD INDEX idx_workflow_task_refresh_due (notify_status, task_status, record_type, del_flag, due_time, task_id)',
  'SELECT 1');
PREPARE task_refresh_due_index_stmt FROM @task_refresh_due_index_sql;
EXECUTE task_refresh_due_index_stmt;
DEALLOCATE PREPARE task_refresh_due_index_stmt;

UPDATE sys_workflow_task t
LEFT JOIN sys_notification_rule r ON r.rule_code = 'TODO_DUE_SOON'
SET t.due_soon_time = CASE
      WHEN r.enabled_flag = 1 AND COALESCE(r.advance_days, 0) > 0
           AND t.notify_time IS NOT NULL AND t.due_time IS NOT NULL
      THEN CASE
           WHEN r.advance_days >= GREATEST(DATEDIFF(DATE(t.due_time), DATE(t.notify_time)) - 1, 0)
           THEN t.notify_time
           ELSE TIMESTAMP(DATE_SUB(DATE(t.due_time), INTERVAL r.advance_days DAY))
           END
      ELSE NULL END,
    t.deadline_remind_stage = CASE
      WHEN t.due_time <= NOW() THEN 2
      WHEN r.enabled_flag = 1 AND COALESCE(r.advance_days, 0) > 0
           AND t.notify_time IS NOT NULL AND t.due_time IS NOT NULL
           AND CASE
               WHEN r.advance_days >= GREATEST(DATEDIFF(DATE(t.due_time), DATE(t.notify_time)) - 1, 0)
               THEN t.notify_time
               ELSE TIMESTAMP(DATE_SUB(DATE(t.due_time), INTERVAL r.advance_days DAY))
               END <= NOW()
           AND t.due_time > NOW()
      THEN 1
      ELSE 0 END,
    t.update_time = NOW()
WHERE t.record_type = 0
  AND t.task_status = 0
  AND COALESCE(t.notify_status, 1) = 1
  AND t.del_flag = '0'
  AND t.due_time IS NOT NULL;

-- 3. 待办创建、激活、完成、转办、撤回和阅读变化时递增用户通知版本
DROP TRIGGER IF EXISTS trg_workflow_task_notification_insert;
DROP TRIGGER IF EXISTS trg_workflow_task_notification_update;
DELIMITER $$
CREATE TRIGGER trg_workflow_task_notification_insert
AFTER INSERT ON sys_workflow_task
FOR EACH ROW
BEGIN
  IF NEW.notify_status = 1 THEN
    INSERT INTO sys_notification_user_state
      (user_id, content_version, attention_version, create_time, update_time)
    VALUES
      (NEW.assignee_user_id, 1, IF(NEW.task_status = 0, 1, 0), NOW(), NOW())
    ON DUPLICATE KEY UPDATE
      content_version = content_version + 1,
      attention_version = attention_version + IF(NEW.task_status = 0, 1, 0),
      update_time = NOW();
  END IF;
END$$

CREATE TRIGGER trg_workflow_task_notification_update
AFTER UPDATE ON sys_workflow_task
FOR EACH ROW
BEGIN
  IF NOT (OLD.assignee_user_id <=> NEW.assignee_user_id)
     OR NOT (OLD.task_status <=> NEW.task_status)
     OR NOT (OLD.read_status <=> NEW.read_status)
     OR NOT (OLD.notify_status <=> NEW.notify_status)
     OR NOT (OLD.deadline_remind_stage <=> NEW.deadline_remind_stage) THEN
    INSERT INTO sys_notification_user_state
      (user_id, content_version, attention_version, create_time, update_time)
    VALUES (OLD.assignee_user_id, 1, 0, NOW(), NOW())
    ON DUPLICATE KEY UPDATE content_version = content_version + 1, update_time = NOW();

    INSERT INTO sys_notification_user_state
      (user_id, content_version, attention_version, create_time, update_time)
    VALUES (
      NEW.assignee_user_id,
      1,
      IF(NEW.task_status = 0 AND NEW.notify_status = 1 AND
         (NOT (OLD.assignee_user_id <=> NEW.assignee_user_id)
          OR OLD.notify_status = 0
          OR NEW.deadline_remind_stage > OLD.deadline_remind_stage), 1, 0),
      NOW(), NOW()
    )
    ON DUPLICATE KEY UPDATE
      content_version = content_version + 1,
      attention_version = attention_version + VALUES(attention_version),
      update_time = NOW();
  END IF;
END$$
DELIMITER ;

-- 4. 系统管理/通知设置菜单及按钮权限
-- 菜单ID按部署库当前最大值严格连续分配，避免与其他增量脚本冲突。
SET @notification_parent_id := (
  SELECT menu_id FROM sys_menu
  WHERE menu_type = 'M' AND path = 'system' AND status = '0' AND del_flag = '0'
  ORDER BY menu_id LIMIT 1
);
SET @notification_menu_id := (SELECT COALESCE(MAX(menu_id), 0) + 1 FROM sys_menu);
INSERT INTO sys_menu
  (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
   menu_type, visible, status, perms, icon, create_by, create_time, remark)
SELECT @notification_menu_id, '通知设置', @notification_parent_id, 90, 'notification-setting',
       'system/NotificationSetting/index', '', 'NotificationSetting', 1, 0,
       'C', '0', '0', 'system:notificationSetting:view', 'bell', 'admin', NOW(), '通知与预警规则配置'
WHERE @notification_parent_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'system:notificationSetting:view');

SET @notification_menu_id := (
  SELECT menu_id FROM sys_menu WHERE perms = 'system:notificationSetting:view' ORDER BY menu_id LIMIT 1
);
SET @notification_button_id := (SELECT COALESCE(MAX(menu_id), 0) + 1 FROM sys_menu);
INSERT INTO sys_menu
  (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
   menu_type, visible, status, perms, icon, create_by, create_time, remark)
SELECT @notification_button_id, '通知设置修改', @notification_menu_id, 1, '', '', NULL, '', 1, 0,
       'F', '0', '0', 'system:notificationSetting:edit', '#', 'admin', NOW(), ''
WHERE @notification_menu_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'system:notificationSetting:edit');

SET @notification_button_id := (SELECT COALESCE(MAX(menu_id), 0) + 1 FROM sys_menu);
INSERT INTO sys_menu
  (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
   menu_type, visible, status, perms, icon, create_by, create_time, remark)
SELECT @notification_button_id, '通知设置恢复默认', @notification_menu_id, 2, '', '', NULL, '', 1, 0,
       'F', '0', '0', 'system:notificationSetting:reset', '#', 'admin', NOW(), ''
WHERE @notification_menu_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'system:notificationSetting:reset');

-- 5. 执行结果核对
SELECT rule_code, rule_name, rule_type, enabled_flag, advance_days,
       TIME_FORMAT(send_time, '%H:%i') AS send_time, nuclear_days, conventional_days, version
FROM sys_notification_rule
WHERE rule_code IN (
  'TODO_DUE_SOON', 'RCA_ANALYSIS_FILL_TIMEOUT', 'RCA_MEASURE_FILL_TIMEOUT',
  'WITNESS_ADVANCE_INTERNAL', 'IWP_AREA_CONFIRM_LEAD',
  'IWP_JOB_AGGREGATE', 'IWP_SATISFACTION_SURVEY', 'AGREEMENT_UNSIGNED', 'DQT_UPLOAD', 'IWP_UNLINKED_NOTICE'
)
ORDER BY rule_id;

SELECT menu_id, menu_name, parent_id, menu_type, path, component, perms, status
FROM sys_menu
WHERE menu_id = @notification_menu_id OR parent_id = @notification_menu_id
ORDER BY menu_type, order_num, menu_id;
