-- ============================================================================
-- 邮件通知数据库回滚脚本（对应 sql/sfjz_mail_notification_upgrade.sql）
--
-- 执行前：
--   1. 先把部署配置 sfjz.mail.enabled 改为 false 并重启后端，停止登记和发送。
--      只需停发邮件时到此为止，不必执行本脚本，业务不受影响。
--   2. 本脚本会删除邮件任务、发送尝试、模板和扫描游标，投递记录不可恢复。
--      如需保留审计记录，先备份：
--      mysqldump <库名> sys_mail_task sys_mail_attempt sys_mail_template sys_mail_scan_cursor > mail_backup.sql
-- 可重复执行：删除索引前检查是否存在，删除表使用 IF EXISTS。
-- ============================================================================

SET NAMES utf8mb4;

-- 1. 菜单、按钮权限及角色授权

DELETE FROM sys_role_menu
WHERE menu_id IN (
  SELECT menu_id FROM (
    SELECT menu_id FROM sys_menu
    WHERE perms IN ('system:mail:view', 'system:mail:query', 'system:mail:handle', 'system:mail:template')
  ) m
);

DELETE FROM sys_menu
WHERE perms IN ('system:mail:view', 'system:mail:query', 'system:mail:handle', 'system:mail:template');

-- 2. 已有表扫描索引

SET @mail_idx_sql := IF(
  EXISTS (SELECT 1 FROM information_schema.STATISTICS
          WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_workflow_task'
            AND INDEX_NAME = 'idx_workflow_task_mail_scan'),
  'ALTER TABLE sys_workflow_task DROP INDEX idx_workflow_task_mail_scan, ALGORITHM=INPLACE, LOCK=NONE',
  'SELECT 1'
);
PREPARE mail_idx_stmt FROM @mail_idx_sql;
EXECUTE mail_idx_stmt;
DEALLOCATE PREPARE mail_idx_stmt;

SET @mail_idx_sql := IF(
  EXISTS (SELECT 1 FROM information_schema.STATISTICS
          WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_business_notification'
            AND INDEX_NAME = 'idx_business_notification_active'),
  'ALTER TABLE sys_business_notification DROP INDEX idx_business_notification_active, ALGORITHM=INPLACE, LOCK=NONE',
  'SELECT 1'
);
PREPARE mail_idx_stmt FROM @mail_idx_sql;
EXECUTE mail_idx_stmt;
DEALLOCATE PREPARE mail_idx_stmt;

SET @mail_idx_sql := IF(
  EXISTS (SELECT 1 FROM information_schema.STATISTICS
          WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_workflow_message_recipient'
            AND INDEX_NAME = 'idx_wf_message_recipient_notify'),
  'ALTER TABLE sys_workflow_message_recipient DROP INDEX idx_wf_message_recipient_notify, ALGORITHM=INPLACE, LOCK=NONE',
  'SELECT 1'
);
PREPARE mail_idx_stmt FROM @mail_idx_sql;
EXECUTE mail_idx_stmt;
DEALLOCATE PREPARE mail_idx_stmt;

-- 3. 邮件表

DROP TABLE IF EXISTS sys_mail_attempt;
DROP TABLE IF EXISTS sys_mail_task;
DROP TABLE IF EXISTS sys_mail_template;
DROP TABLE IF EXISTS sys_mail_scan_cursor;

-- 4. 执行结果核对（三项均应为 0）

SELECT COUNT(*) AS mail_menu_count
FROM sys_menu
WHERE perms IN ('system:mail:view', 'system:mail:query', 'system:mail:handle', 'system:mail:template');

SELECT COUNT(*) AS mail_index_count
FROM information_schema.STATISTICS
WHERE table_schema = DATABASE()
  AND index_name IN ('idx_workflow_task_mail_scan', 'idx_business_notification_active', 'idx_wf_message_recipient_notify');

SELECT COUNT(*) AS mail_table_count
FROM information_schema.TABLES
WHERE table_schema = DATABASE()
  AND table_name IN ('sys_mail_task', 'sys_mail_attempt', 'sys_mail_template', 'sys_mail_scan_cursor');
