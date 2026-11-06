-- PostgreSQL：RCA 责任判定与纠正措施合并前的全量物理清理。
-- 仅交付，禁止随应用启动自动执行。连接到明确的目标数据库后整份执行，不内置 USE 或跨库操作。
-- 必须先停止业务写入及通知/邮件调度，等待正在发送的任务结束，再于上线停写窗口执行。
-- 清理全部状态、全部 del_flag（包括已逻辑删除）和 RCA 专属孤立流程；不按时间过滤。
-- 再次执行会删除届时全部 RCA，不能作为上线后的例行维护脚本。
-- 附件只删除数据库引用/元数据，不删除服务器原文件，也无法撤回已经发出的邮件。
-- 来源见证计划、工作联系单、流程配置/发布快照、编号规则、主键序列及通用系统审计不修改。
-- 不生成永久备份表；提交后只能从执行前的库外备份恢复，事务内任一错误均回滚。
-- 执行顺序：锁定目标相关表 -> 冻结目标集 -> 数量预览 -> 子表到主表删除 -> 残留断言 -> 提交。

BEGIN;
SET LOCAL lock_timeout = '5s';
SET LOCAL statement_timeout = '60s';

-- 锁阻止执行期间的新写入；不能替代停调度（已在内存中的邮件仍可能被发出）。
LOCK TABLE sf_rca_report, sys_workflow_instance, sys_workflow_task, sys_workflow_log,
    sys_workflow_message, sys_workflow_message_recipient, sys_business_notification,
    sys_mail_task, sys_mail_attempt, sf_kb_document, sf_kb_document_revision,
    sf_kb_document_tag, sf_kb_attachment, sf_kb_attachment_access_audit
    IN SHARE ROW EXCLUSIVE MODE;

SELECT current_database() AS cleanup_database, clock_timestamp() AS cleanup_started_at;

CREATE TEMP TABLE tmp_rca_cleanup_reports ON COMMIT DROP AS
SELECT report_id AS id FROM sf_rca_report
 WHERE TRUE;
ALTER TABLE tmp_rca_cleanup_reports ADD PRIMARY KEY (id);

CREATE TEMP TABLE tmp_rca_cleanup_instances ON COMMIT DROP AS
SELECT instance_id AS id FROM sys_workflow_instance
 WHERE form_key = 3;
ALTER TABLE tmp_rca_cleanup_instances ADD PRIMARY KEY (id);

CREATE TEMP TABLE tmp_rca_cleanup_tasks ON COMMIT DROP AS
SELECT task_id AS id FROM sys_workflow_task
 WHERE form_key = 3 OR instance_id IN (SELECT id FROM tmp_rca_cleanup_instances);
ALTER TABLE tmp_rca_cleanup_tasks ADD PRIMARY KEY (id);

CREATE TEMP TABLE tmp_rca_cleanup_messages ON COMMIT DROP AS
SELECT message_id AS id FROM sys_workflow_message
 WHERE form_key = 3 OR instance_id IN (SELECT id FROM tmp_rca_cleanup_instances);
ALTER TABLE tmp_rca_cleanup_messages ADD PRIMARY KEY (id);

CREATE TEMP TABLE tmp_rca_cleanup_recipients ON COMMIT DROP AS
SELECT recipient_id AS id FROM sys_workflow_message_recipient
 WHERE instance_id IN (SELECT id FROM tmp_rca_cleanup_instances) OR message_id IN (SELECT id FROM tmp_rca_cleanup_messages);
ALTER TABLE tmp_rca_cleanup_recipients ADD PRIMARY KEY (id);

CREATE TEMP TABLE tmp_rca_cleanup_notifications ON COMMIT DROP AS
SELECT notification_id AS id FROM sys_business_notification
 WHERE form_key = 3 OR business_type = 'RCA_ANALYSIS_FILL_COMPLETED';
ALTER TABLE tmp_rca_cleanup_notifications ADD PRIMARY KEY (id);

CREATE TEMP TABLE tmp_rca_cleanup_mails ON COMMIT DROP AS
SELECT mail_id AS id FROM sys_mail_task
 WHERE form_key = 3 OR business_type = 'RCA_ANALYSIS_FILL_COMPLETED'
    OR instance_id IN (SELECT id FROM tmp_rca_cleanup_instances)
    OR (source_type = 0 AND source_id IN (SELECT id FROM tmp_rca_cleanup_tasks))
    OR (source_type = 1 AND source_id IN (SELECT id FROM tmp_rca_cleanup_notifications))
    OR (source_type = 2 AND source_id IN (SELECT id FROM tmp_rca_cleanup_recipients));
ALTER TABLE tmp_rca_cleanup_mails ADD PRIMARY KEY (id);

CREATE TEMP TABLE tmp_rca_cleanup_documents ON COMMIT DROP AS
SELECT document_id AS id FROM sf_kb_document
 WHERE rca_report_id IS NOT NULL;
ALTER TABLE tmp_rca_cleanup_documents ADD PRIMARY KEY (id);

CREATE TEMP TABLE tmp_rca_cleanup_attachments ON COMMIT DROP AS
SELECT attachment_id AS id FROM sf_kb_attachment
 WHERE document_id IN (SELECT id FROM tmp_rca_cleanup_documents);
ALTER TABLE tmp_rca_cleanup_attachments ADD PRIMARY KEY (id);

-- 预览与实际删除使用完全相同的目标条件。
SELECT 'sys_mail_attempt' AS table_name, count(*) AS target_count FROM sys_mail_attempt WHERE mail_id IN (SELECT id FROM tmp_rca_cleanup_mails)
UNION ALL
SELECT 'sys_mail_task' AS table_name, count(*) AS target_count FROM sys_mail_task WHERE mail_id IN (SELECT id FROM tmp_rca_cleanup_mails)
UNION ALL
SELECT 'sys_business_notification' AS table_name, count(*) AS target_count FROM sys_business_notification WHERE notification_id IN (SELECT id FROM tmp_rca_cleanup_notifications)
UNION ALL
SELECT 'sys_workflow_message_recipient' AS table_name, count(*) AS target_count FROM sys_workflow_message_recipient WHERE recipient_id IN (SELECT id FROM tmp_rca_cleanup_recipients)
UNION ALL
SELECT 'sys_workflow_message' AS table_name, count(*) AS target_count FROM sys_workflow_message WHERE message_id IN (SELECT id FROM tmp_rca_cleanup_messages)
UNION ALL
SELECT 'sys_workflow_log' AS table_name, count(*) AS target_count FROM sys_workflow_log WHERE form_key = 3 OR instance_id IN (SELECT id FROM tmp_rca_cleanup_instances) OR task_id IN (SELECT id FROM tmp_rca_cleanup_tasks)
UNION ALL
SELECT 'sys_workflow_task' AS table_name, count(*) AS target_count FROM sys_workflow_task WHERE task_id IN (SELECT id FROM tmp_rca_cleanup_tasks)
UNION ALL
SELECT 'sys_workflow_instance' AS table_name, count(*) AS target_count FROM sys_workflow_instance WHERE instance_id IN (SELECT id FROM tmp_rca_cleanup_instances)
UNION ALL
SELECT 'sf_kb_attachment_access_audit' AS table_name, count(*) AS target_count FROM sf_kb_attachment_access_audit WHERE document_id IN (SELECT id FROM tmp_rca_cleanup_documents) OR attachment_id IN (SELECT id FROM tmp_rca_cleanup_attachments)
UNION ALL
SELECT 'sf_kb_document_revision' AS table_name, count(*) AS target_count FROM sf_kb_document_revision WHERE document_id IN (SELECT id FROM tmp_rca_cleanup_documents)
UNION ALL
SELECT 'sf_kb_document_tag' AS table_name, count(*) AS target_count FROM sf_kb_document_tag WHERE document_id IN (SELECT id FROM tmp_rca_cleanup_documents)
UNION ALL
SELECT 'sf_kb_attachment' AS table_name, count(*) AS target_count FROM sf_kb_attachment WHERE attachment_id IN (SELECT id FROM tmp_rca_cleanup_attachments)
UNION ALL
SELECT 'sf_kb_document' AS table_name, count(*) AS target_count FROM sf_kb_document WHERE document_id IN (SELECT id FROM tmp_rca_cleanup_documents)
UNION ALL
SELECT 'sf_rca_report' AS table_name, count(*) AS target_count FROM sf_rca_report WHERE report_id IN (SELECT id FROM tmp_rca_cleanup_reports)
ORDER BY table_name;

CREATE TEMP TABLE tmp_rca_cleanup_result (table_name text PRIMARY KEY, deleted_count bigint NOT NULL) ON COMMIT DROP;

WITH deleted AS (
    DELETE FROM sys_mail_attempt WHERE mail_id IN (SELECT id FROM tmp_rca_cleanup_mails)
    RETURNING attempt_id
)
INSERT INTO tmp_rca_cleanup_result SELECT 'sys_mail_attempt', count(*) FROM deleted;

WITH deleted AS (
    DELETE FROM sys_mail_task WHERE mail_id IN (SELECT id FROM tmp_rca_cleanup_mails)
    RETURNING mail_id
)
INSERT INTO tmp_rca_cleanup_result SELECT 'sys_mail_task', count(*) FROM deleted;

WITH deleted AS (
    DELETE FROM sys_business_notification WHERE notification_id IN (SELECT id FROM tmp_rca_cleanup_notifications)
    RETURNING notification_id
)
INSERT INTO tmp_rca_cleanup_result SELECT 'sys_business_notification', count(*) FROM deleted;

WITH deleted AS (
    DELETE FROM sys_workflow_message_recipient WHERE recipient_id IN (SELECT id FROM tmp_rca_cleanup_recipients)
    RETURNING recipient_id
)
INSERT INTO tmp_rca_cleanup_result SELECT 'sys_workflow_message_recipient', count(*) FROM deleted;

WITH deleted AS (
    DELETE FROM sys_workflow_message WHERE message_id IN (SELECT id FROM tmp_rca_cleanup_messages)
    RETURNING message_id
)
INSERT INTO tmp_rca_cleanup_result SELECT 'sys_workflow_message', count(*) FROM deleted;

WITH deleted AS (
    DELETE FROM sys_workflow_log WHERE form_key = 3 OR instance_id IN (SELECT id FROM tmp_rca_cleanup_instances) OR task_id IN (SELECT id FROM tmp_rca_cleanup_tasks)
    RETURNING log_id
)
INSERT INTO tmp_rca_cleanup_result SELECT 'sys_workflow_log', count(*) FROM deleted;

WITH deleted AS (
    DELETE FROM sys_workflow_task WHERE task_id IN (SELECT id FROM tmp_rca_cleanup_tasks)
    RETURNING task_id
)
INSERT INTO tmp_rca_cleanup_result SELECT 'sys_workflow_task', count(*) FROM deleted;

WITH deleted AS (
    DELETE FROM sys_workflow_instance WHERE instance_id IN (SELECT id FROM tmp_rca_cleanup_instances)
    RETURNING instance_id
)
INSERT INTO tmp_rca_cleanup_result SELECT 'sys_workflow_instance', count(*) FROM deleted;

WITH deleted AS (
    DELETE FROM sf_kb_attachment_access_audit WHERE document_id IN (SELECT id FROM tmp_rca_cleanup_documents) OR attachment_id IN (SELECT id FROM tmp_rca_cleanup_attachments)
    RETURNING audit_id
)
INSERT INTO tmp_rca_cleanup_result SELECT 'sf_kb_attachment_access_audit', count(*) FROM deleted;

WITH deleted AS (
    DELETE FROM sf_kb_document_revision WHERE document_id IN (SELECT id FROM tmp_rca_cleanup_documents)
    RETURNING revision_id
)
INSERT INTO tmp_rca_cleanup_result SELECT 'sf_kb_document_revision', count(*) FROM deleted;

WITH deleted AS (
    DELETE FROM sf_kb_document_tag WHERE document_id IN (SELECT id FROM tmp_rca_cleanup_documents)
    RETURNING tag_id
)
INSERT INTO tmp_rca_cleanup_result SELECT 'sf_kb_document_tag', count(*) FROM deleted;

WITH deleted AS (
    DELETE FROM sf_kb_attachment WHERE attachment_id IN (SELECT id FROM tmp_rca_cleanup_attachments)
    RETURNING attachment_id
)
INSERT INTO tmp_rca_cleanup_result SELECT 'sf_kb_attachment', count(*) FROM deleted;

WITH deleted AS (
    DELETE FROM sf_kb_document WHERE document_id IN (SELECT id FROM tmp_rca_cleanup_documents)
    RETURNING document_id
)
INSERT INTO tmp_rca_cleanup_result SELECT 'sf_kb_document', count(*) FROM deleted;

WITH deleted AS (
    DELETE FROM sf_rca_report WHERE report_id IN (SELECT id FROM tmp_rca_cleanup_reports)
    RETURNING report_id
)
INSERT INTO tmp_rca_cleanup_result SELECT 'sf_rca_report', count(*) FROM deleted;

-- 提交前核验：任一目标记录残留则抛错，整批事务不能提交。
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM sys_mail_attempt WHERE mail_id IN (SELECT id FROM tmp_rca_cleanup_mails)) THEN
        RAISE EXCEPTION 'RCA 清理失败：sys_mail_attempt 仍有目标记录，已回滚';
    END IF;
    IF EXISTS (SELECT 1 FROM sys_mail_task WHERE mail_id IN (SELECT id FROM tmp_rca_cleanup_mails)) THEN
        RAISE EXCEPTION 'RCA 清理失败：sys_mail_task 仍有目标记录，已回滚';
    END IF;
    IF EXISTS (SELECT 1 FROM sys_business_notification WHERE notification_id IN (SELECT id FROM tmp_rca_cleanup_notifications)) THEN
        RAISE EXCEPTION 'RCA 清理失败：sys_business_notification 仍有目标记录，已回滚';
    END IF;
    IF EXISTS (SELECT 1 FROM sys_workflow_message_recipient WHERE recipient_id IN (SELECT id FROM tmp_rca_cleanup_recipients)) THEN
        RAISE EXCEPTION 'RCA 清理失败：sys_workflow_message_recipient 仍有目标记录，已回滚';
    END IF;
    IF EXISTS (SELECT 1 FROM sys_workflow_message WHERE message_id IN (SELECT id FROM tmp_rca_cleanup_messages)) THEN
        RAISE EXCEPTION 'RCA 清理失败：sys_workflow_message 仍有目标记录，已回滚';
    END IF;
    IF EXISTS (SELECT 1 FROM sys_workflow_log WHERE form_key = 3 OR instance_id IN (SELECT id FROM tmp_rca_cleanup_instances) OR task_id IN (SELECT id FROM tmp_rca_cleanup_tasks)) THEN
        RAISE EXCEPTION 'RCA 清理失败：sys_workflow_log 仍有目标记录，已回滚';
    END IF;
    IF EXISTS (SELECT 1 FROM sys_workflow_task WHERE task_id IN (SELECT id FROM tmp_rca_cleanup_tasks)) THEN
        RAISE EXCEPTION 'RCA 清理失败：sys_workflow_task 仍有目标记录，已回滚';
    END IF;
    IF EXISTS (SELECT 1 FROM sys_workflow_instance WHERE instance_id IN (SELECT id FROM tmp_rca_cleanup_instances)) THEN
        RAISE EXCEPTION 'RCA 清理失败：sys_workflow_instance 仍有目标记录，已回滚';
    END IF;
    IF EXISTS (SELECT 1 FROM sf_kb_attachment_access_audit WHERE document_id IN (SELECT id FROM tmp_rca_cleanup_documents) OR attachment_id IN (SELECT id FROM tmp_rca_cleanup_attachments)) THEN
        RAISE EXCEPTION 'RCA 清理失败：sf_kb_attachment_access_audit 仍有目标记录，已回滚';
    END IF;
    IF EXISTS (SELECT 1 FROM sf_kb_document_revision WHERE document_id IN (SELECT id FROM tmp_rca_cleanup_documents)) THEN
        RAISE EXCEPTION 'RCA 清理失败：sf_kb_document_revision 仍有目标记录，已回滚';
    END IF;
    IF EXISTS (SELECT 1 FROM sf_kb_document_tag WHERE document_id IN (SELECT id FROM tmp_rca_cleanup_documents)) THEN
        RAISE EXCEPTION 'RCA 清理失败：sf_kb_document_tag 仍有目标记录，已回滚';
    END IF;
    IF EXISTS (SELECT 1 FROM sf_kb_attachment WHERE attachment_id IN (SELECT id FROM tmp_rca_cleanup_attachments)) THEN
        RAISE EXCEPTION 'RCA 清理失败：sf_kb_attachment 仍有目标记录，已回滚';
    END IF;
    IF EXISTS (SELECT 1 FROM sf_kb_document WHERE document_id IN (SELECT id FROM tmp_rca_cleanup_documents)) THEN
        RAISE EXCEPTION 'RCA 清理失败：sf_kb_document 仍有目标记录，已回滚';
    END IF;
    IF EXISTS (SELECT 1 FROM sf_rca_report WHERE report_id IN (SELECT id FROM tmp_rca_cleanup_reports)) THEN
        RAISE EXCEPTION 'RCA 清理失败：sf_rca_report 仍有目标记录，已回滚';
    END IF;
END $$;

SELECT table_name, deleted_count FROM tmp_rca_cleanup_result ORDER BY table_name;

COMMIT;
