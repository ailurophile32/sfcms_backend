-- ============================================================================
-- 邮件通知数据库升级脚本
--
-- 方案：sfjzcms_ui/docs/mail-notification-implementation-plan.md 第 6 章。
-- 执行顺序：数据库升级 -> 发布后端（sfjz.mail.enabled=false）-> 发布前端 -> 登录后刷新动态菜单。
-- 脚本范围：4 张邮件表、3 个已有表扫描索引、15 条模板默认值、邮件管理菜单及按钮权限。
-- 可重复执行：建表、加索引、模板和菜单均做幂等处理。
-- 注意：
--   1. sys_workflow_task 数据量较大，请在低峰时段执行；加索引使用 INPLACE/LOCK=NONE，不阻塞读写。
--   2. 本脚本不写扫描游标。后端首次以 enabled=true 启动时把游标初始化为当时时刻，因此不补发历史消息。
--   3. 本脚本不批量修改 sys_role_menu，非超级管理员请在角色管理中按需授权。
--   4. 暂停发送由部署配置 sfjz.mail.paused 控制，不落库。
-- 回滚脚本：sql/sfjz_mail_notification_rollback.sql
-- ============================================================================

SET NAMES utf8mb4;

-- 1. 邮件表

CREATE TABLE IF NOT EXISTS sys_mail_task (
  mail_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '邮件任务ID',
  entry_key CHAR(32) NOT NULL COMMENT '邮件链接标识，随机生成，不是登录凭据',
  mail_type TINYINT UNSIGNED NOT NULL COMMENT '邮件类型（0流程待办 1转办待办 2RCA协填 3附件上传协作 4流程抄送 5下达通知 6办结通知 7沟通留言 8待办临期 9待办逾期 10见证提前通知 11协议未签订预警 12电气通上传提醒 13IWP未关联通知单预警 14RCA协填完成通知 15RCA纠正措施完成通知）',
  source_type TINYINT UNSIGNED NOT NULL COMMENT '来源类型（0流程任务 1业务通知 2沟通留言接收人）',
  source_id BIGINT NOT NULL COMMENT '来源ID：task_id、notification_id 或 recipient_id',
  occurrence_time DATETIME NOT NULL COMMENT '来源本次生效时间，作为批次标识',
  instance_id BIGINT DEFAULT NULL COMMENT '流程实例ID',
  form_key TINYINT UNSIGNED DEFAULT NULL COMMENT '业务表单编码，与 sys_workflow_instance.form_key 一致',
  business_type VARCHAR(64) DEFAULT NULL COMMENT '业务通知的业务类型编码，与 sys_business_notification.business_type 一致',
  business_id BIGINT DEFAULT NULL COMMENT '业务主键',
  business_no VARCHAR(100) NOT NULL DEFAULT '' COMMENT '业务单号快照',
  business_name VARCHAR(100) NOT NULL DEFAULT '' COMMENT '业务类型名称快照',
  node_name VARCHAR(100) NOT NULL DEFAULT '' COMMENT '节点名称快照',
  recipient_user_id BIGINT NOT NULL COMMENT '收件人用户ID',
  recipient_name VARCHAR(100) NOT NULL DEFAULT '' COMMENT '收件人昵称快照',
  recipient_email VARCHAR(100) NOT NULL DEFAULT '' COMMENT '最近一次发送使用的邮箱',
  template_id BIGINT NOT NULL COMMENT '生成时使用的模板ID',
  template_version INT UNSIGNED NOT NULL COMMENT '生成时使用的模板版本',
  subject VARCHAR(200) NOT NULL COMMENT '邮件标题快照',
  body_html TEXT NOT NULL COMMENT '邮件正文快照',
  mail_status TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '状态（0待发送 1发送中 2SMTP已接受 3发送失败 4结果未知 5邮箱缺失 6已取消）',
  attempt_count TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '已尝试发送次数',
  next_attempt_time DATETIME DEFAULT NULL COMMENT '下次自动发送时间，NULL表示不再自动发送',
  lock_token CHAR(32) DEFAULT NULL COMMENT '领取任务令牌',
  lock_until DATETIME DEFAULT NULL COMMENT '发送租约到期时间',
  status_reason VARCHAR(500) NOT NULL DEFAULT '' COMMENT '最近一次状态变化原因',
  smtp_message_id VARCHAR(200) NOT NULL DEFAULT '' COMMENT '邮件头 Message-ID',
  accepted_time DATETIME DEFAULT NULL COMMENT 'SMTP接受时间',
  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '生成时间',
  update_by VARCHAR(64) NOT NULL DEFAULT '' COMMENT '最近人工操作账号，系统处理为空',
  update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  del_flag VARCHAR(20) NOT NULL DEFAULT '0' COMMENT '删除标记：0未删除，删除后写入本行自增主键值',
  PRIMARY KEY (mail_id),
  UNIQUE KEY uk_mail_task_source (source_type, source_id, recipient_user_id, mail_type, occurrence_time, del_flag),
  UNIQUE KEY uk_mail_task_entry (entry_key),
  KEY idx_mail_task_dispatch (mail_status, next_attempt_time, mail_id),
  KEY idx_mail_task_time (create_time, mail_id),
  KEY idx_mail_task_business_no (business_no, create_time),
  KEY idx_mail_task_recipient (recipient_user_id, create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='邮件任务与投递状态';

CREATE TABLE IF NOT EXISTS sys_mail_attempt (
  attempt_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '发送尝试ID',
  mail_id BIGINT NOT NULL COMMENT '邮件任务ID',
  attempt_no TINYINT UNSIGNED NOT NULL COMMENT '第几次尝试',
  recipient_email VARCHAR(100) NOT NULL COMMENT '本次使用的邮箱',
  attempt_result TINYINT UNSIGNED NOT NULL COMMENT '结果（0已接受 1临时失败 2永久失败 3结果未知）',
  smtp_code SMALLINT UNSIGNED DEFAULT NULL COMMENT 'SMTP返回码',
  response_text VARCHAR(500) NOT NULL DEFAULT '' COMMENT '响应或异常摘要，不含凭据和堆栈',
  start_time DATETIME NOT NULL COMMENT '开始时间',
  duration_ms INT UNSIGNED NOT NULL DEFAULT 0 COMMENT '耗时（毫秒）',
  del_flag VARCHAR(20) NOT NULL DEFAULT '0' COMMENT '删除标记：0未删除，删除后写入本行自增主键值',
  PRIMARY KEY (attempt_id),
  UNIQUE KEY uk_mail_attempt (mail_id, attempt_no, del_flag)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='邮件发送尝试记录';

CREATE TABLE IF NOT EXISTS sys_mail_template (
  template_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '模板ID',
  mail_type TINYINT UNSIGNED NOT NULL COMMENT '邮件类型，编码同 sys_mail_task.mail_type',
  subject_template VARCHAR(200) NOT NULL COMMENT '标题模板',
  body_template VARCHAR(1000) NOT NULL COMMENT '正文导语模板',
  card_fields VARCHAR(100) NOT NULL COMMENT '业务信息卡片字段，JSON数组（0业务单号 1事项摘要 2当前节点 3发起人 4截止时间）',
  cta_text VARCHAR(20) NOT NULL COMMENT '按钮文字',
  default_subject VARCHAR(200) NOT NULL COMMENT '默认标题模板',
  default_body VARCHAR(1000) NOT NULL COMMENT '默认正文导语模板',
  default_card_fields VARCHAR(100) NOT NULL COMMENT '默认卡片字段，编码同 card_fields',
  default_cta VARCHAR(20) NOT NULL COMMENT '默认按钮文字',
  version INT UNSIGNED NOT NULL DEFAULT 1 COMMENT '模板版本，兼作乐观锁',
  create_by VARCHAR(64) NOT NULL DEFAULT '' COMMENT '创建者',
  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  update_by VARCHAR(64) NOT NULL DEFAULT '' COMMENT '更新者',
  update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  del_flag VARCHAR(20) NOT NULL DEFAULT '0' COMMENT '删除标记：0未删除，删除后写入本行自增主键值',
  PRIMARY KEY (template_id),
  UNIQUE KEY uk_mail_template_type (mail_type, del_flag)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='邮件模板';

CREATE TABLE IF NOT EXISTS sys_mail_scan_cursor (
  scan_type TINYINT UNSIGNED NOT NULL COMMENT '扫描类型（0待办与流程通知 1待办临期 2待办逾期 3业务提醒 4沟通留言）',
  watermark_time DATETIME NOT NULL COMMENT '已扫描到的时间',
  update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (scan_type)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='邮件登记扫描游标';

-- 2. 已有表扫描索引（只加索引，不改字段）

SET @mail_idx_sql := IF(
  EXISTS (SELECT 1 FROM information_schema.STATISTICS
          WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_workflow_task'
            AND INDEX_NAME = 'idx_workflow_task_mail_scan'),
  'SELECT 1',
  'ALTER TABLE sys_workflow_task ADD INDEX idx_workflow_task_mail_scan (notify_status, task_status, del_flag, notify_time, task_id), ALGORITHM=INPLACE, LOCK=NONE'
);
PREPARE mail_idx_stmt FROM @mail_idx_sql;
EXECUTE mail_idx_stmt;
DEALLOCATE PREPARE mail_idx_stmt;

SET @mail_idx_sql := IF(
  EXISTS (SELECT 1 FROM information_schema.STATISTICS
          WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_business_notification'
            AND INDEX_NAME = 'idx_business_notification_active'),
  'SELECT 1',
  'ALTER TABLE sys_business_notification ADD INDEX idx_business_notification_active (notification_status, active_time, notification_id), ALGORITHM=INPLACE, LOCK=NONE'
);
PREPARE mail_idx_stmt FROM @mail_idx_sql;
EXECUTE mail_idx_stmt;
DEALLOCATE PREPARE mail_idx_stmt;

SET @mail_idx_sql := IF(
  EXISTS (SELECT 1 FROM information_schema.STATISTICS
          WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_workflow_message_recipient'
            AND INDEX_NAME = 'idx_wf_message_recipient_notify'),
  'SELECT 1',
  'ALTER TABLE sys_workflow_message_recipient ADD INDEX idx_wf_message_recipient_notify (notify_time, recipient_id), ALGORITHM=INPLACE, LOCK=NONE'
);
PREPARE mail_idx_stmt FROM @mail_idx_sql;
EXECUTE mail_idx_stmt;
DEALLOCATE PREPARE mail_idx_stmt;

-- 3. 模板默认值
-- 变量只允许：收件人、业务类型、业务单号、事项摘要、当前节点、发起人、截止时间、发送时间。
-- “发起人”固定指流程发起人；转办人、邀请人、留言人不在变量范围内，模板正文不引用。
-- 正文换行用 CHAR(10)，不依赖 sql_mode 是否解析反斜杠转义。

INSERT INTO sys_mail_template
  (mail_type, subject_template, body_template, card_fields, cta_text,
   default_subject, default_body, default_card_fields, default_cta,
   version, create_by, create_time, update_by, update_time)
SELECT d.mail_type, d.subject_template, d.body_template, d.card_fields, d.cta_text,
       d.subject_template, d.body_template, d.card_fields, d.cta_text,
       1, 'upgrade', NOW(), 'upgrade', NOW()
FROM (
  SELECT 0 AS mail_type,
         '[待办] {{业务类型}} {{业务单号}} 待您办理 · {{当前节点}}' AS subject_template,
         CONCAT('{{收件人}}，您好：', CHAR(10), '{{业务类型}} {{业务单号}} 已流转到“{{当前节点}}”，需要您办理。') AS body_template,
         '[0,1,2,3,4]' AS card_fields, '前往 CMS 办理' AS cta_text
  UNION ALL SELECT 1, '[待办] {{业务类型}} {{业务单号}} 已转办给您 · {{当前节点}}',
         CONCAT('{{收件人}}，您好：', CHAR(10), '“{{当前节点}}”待办已转办给您，请及时处理。'),
         '[0,1,2,3,4]', '前往 CMS 办理'
  UNION ALL SELECT 2, '[协填] {{业务单号}} RCA 分析邀请您协助填写',
         CONCAT('{{收件人}}，您好：', CHAR(10), '您被邀请协助填写 RCA 分析内容，请在截止时间前提交。'),
         '[0,1,2,3,4]', '前往协填'
  UNION ALL SELECT 3, '[协作] {{业务类型}} {{业务单号}} 请上传附件',
         CONCAT('{{收件人}}，您好：', CHAR(10), '请您为以下事项上传附件。'),
         '[0,1,3,4]', '前往上传'
  UNION ALL SELECT 4, '[抄送] {{业务类型}} {{业务单号}} · {{当前节点}}',
         CONCAT('{{收件人}}，您好：', CHAR(10), '以下事项已抄送给您，供知悉。'),
         '[0,1,2,3]', '在 CMS 查看'
  UNION ALL SELECT 5, '[下达] {{业务类型}} {{业务单号}} 已下达',
         CONCAT('{{收件人}}，您好：', CHAR(10), '{{业务类型}}已下达，请及时关注。'),
         '[0,1,3]', '在 CMS 查看'
  UNION ALL SELECT 6, '[办结] {{业务类型}} {{业务单号}} 已办结',
         CONCAT('{{收件人}}，您好：', CHAR(10), '以下流程已办结，供知悉。'),
         '[0,1]', '在 CMS 查看'
  UNION ALL SELECT 7, '[留言] {{业务类型}} {{业务单号}} 有新的沟通留言',
         CONCAT('{{收件人}}，您好：', CHAR(10), '您在“{{当前节点}}”收到一条沟通留言，请登录 CMS 查看并回复。'),
         '[0,1,2]', '查看留言'
  UNION ALL SELECT 8, '[临期] {{业务单号}} 待办将于 {{截止时间}} 到期',
         CONCAT('{{收件人}}，您好：', CHAR(10), '以下待办即将到期，请尽快办理。'),
         '[0,1,2,4]', '前往 CMS 办理'
  UNION ALL SELECT 9, '[逾期] {{业务单号}} 待办已逾期',
         CONCAT('{{收件人}}，您好：', CHAR(10), '以下待办已超过截止时间，请尽快办理。'),
         '[0,1,2,4]', '前往 CMS 办理'
  UNION ALL SELECT 10, '[提醒] 工号 {{业务单号}} 厂内见证计划到达提前通知日期',
         CONCAT('{{收件人}}，您好：', CHAR(10), '以下厂内见证计划已到达提前通知日期，请安排见证通知。'),
         '[0,1,4]', '在 CMS 查看'
  UNION ALL SELECT 11, '[预警] 工号 {{业务单号}} 监造协议尚未签订',
         CONCAT('{{收件人}}，您好：', CHAR(10), '以下监造协议尚未完成签订，请跟进。'),
         '[0,1]', '在 CMS 查看'
  UNION ALL SELECT 12, '[提醒] 有新的电气通资料待处理',
         CONCAT('{{收件人}}，您好：', CHAR(10), '以下电气通资料待处理，请登录 CMS 处理。'),
         '[1]', '前往处理'
  UNION ALL SELECT 13, '[预警] 工号 {{业务单号}} 厂内见证计划未关联通知单',
         CONCAT('{{收件人}}，您好：', CHAR(10), '以下厂内见证计划尚未关联见证通知单，请及时处理。'),
         '[0,1,4]', '在 CMS 查看'
  UNION ALL SELECT 14, '[通知] RCA {{业务单号}} 原因分析协填已完成',
         CONCAT('{{收件人}}，您好：', CHAR(10), '有分析人员完成了原因分析协填，请及时查看。'),
         '[0,1]', '在 CMS 查看'
  UNION ALL SELECT 15, '[通知] RCA {{业务单号}} 纠正措施已完成',
         CONCAT('{{收件人}}，您好：', CHAR(10), '{{事项摘要}}'),
         '[0,1]', '在 CMS 查看'
) d
WHERE NOT EXISTS (
  SELECT 1 FROM sys_mail_template t WHERE t.mail_type = d.mail_type AND t.del_flag = '0'
);

-- 4. 系统管理/邮件管理菜单及按钮权限
-- 菜单ID按部署库当前最大值严格连续分配，避免与其他增量脚本冲突。

SET @mail_parent_id := (
  SELECT menu_id FROM sys_menu
  WHERE menu_type = 'M' AND path = 'system' AND status = '0' AND del_flag = '0'
  ORDER BY menu_id LIMIT 1
);
SET @mail_menu_id := (SELECT COALESCE(MAX(menu_id), 0) + 1 FROM sys_menu);
INSERT INTO sys_menu
  (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
   menu_type, visible, status, perms, icon, create_by, create_time, remark)
SELECT @mail_menu_id, '邮件管理', @mail_parent_id, 91, 'mail',
       'system/MailManagement/index', '', 'MailManagement', 1, 0,
       'C', '0', '0', 'system:mail:view', 'MailOutlined', 'admin', NOW(), '邮件投递记录、模板与运行状态'
WHERE @mail_parent_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'system:mail:view');

SET @mail_menu_id := (
  SELECT menu_id FROM sys_menu WHERE perms = 'system:mail:view' ORDER BY menu_id LIMIT 1
);

SET @mail_button_id := (SELECT COALESCE(MAX(menu_id), 0) + 1 FROM sys_menu);
INSERT INTO sys_menu
  (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
   menu_type, visible, status, perms, icon, create_by, create_time, remark)
SELECT @mail_button_id, '邮件查询', @mail_menu_id, 1, '', '', NULL, '', 1, 0,
       'F', '0', '0', 'system:mail:query', '#', 'admin', NOW(), ''
WHERE @mail_menu_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'system:mail:query');

SET @mail_button_id := (SELECT COALESCE(MAX(menu_id), 0) + 1 FROM sys_menu);
INSERT INTO sys_menu
  (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
   menu_type, visible, status, perms, icon, create_by, create_time, remark)
SELECT @mail_button_id, '邮件处理', @mail_menu_id, 2, '', '', NULL, '', 1, 0,
       'F', '0', '0', 'system:mail:handle', '#', 'admin', NOW(), '重试、取消、标记已处理、重新获取邮箱、检测连接'
WHERE @mail_menu_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'system:mail:handle');

SET @mail_button_id := (SELECT COALESCE(MAX(menu_id), 0) + 1 FROM sys_menu);
INSERT INTO sys_menu
  (menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
   menu_type, visible, status, perms, icon, create_by, create_time, remark)
SELECT @mail_button_id, '邮件模板维护', @mail_menu_id, 3, '', '', NULL, '', 1, 0,
       'F', '0', '0', 'system:mail:template', '#', 'admin', NOW(), '修改模板、恢复默认'
WHERE @mail_menu_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'system:mail:template');

-- 5. 执行结果核对

SELECT table_name, table_comment
FROM information_schema.TABLES
WHERE table_schema = DATABASE()
  AND table_name IN ('sys_mail_task', 'sys_mail_attempt', 'sys_mail_template', 'sys_mail_scan_cursor')
ORDER BY table_name;

SELECT table_name, index_name, GROUP_CONCAT(column_name ORDER BY seq_in_index) AS columns
FROM information_schema.STATISTICS
WHERE table_schema = DATABASE()
  AND index_name IN ('idx_workflow_task_mail_scan', 'idx_business_notification_active', 'idx_wf_message_recipient_notify')
GROUP BY table_name, index_name
ORDER BY table_name;

SELECT mail_type, subject_template, card_fields, cta_text, version
FROM sys_mail_template
WHERE del_flag = '0'
ORDER BY mail_type;

SELECT menu_id, menu_name, parent_id, menu_type, path, component, perms, icon, status
FROM sys_menu
WHERE menu_id = @mail_menu_id OR parent_id = @mail_menu_id
ORDER BY menu_type, order_num, menu_id;
