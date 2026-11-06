-- PostgreSQL：见证通知日期范围改造前的全量物理清理。仅交付，不自动执行。
-- 覆盖厂内/供方、全部状态、全部 del_flag 和 form_key=4 的专属孤立流程。
-- 执行前备份数据库，并停止业务写入、通知及邮件调度，等待在途发送结束。
-- 连接到明确目标数据库后整份执行，不内置数据库切换；重复执行会删除届时全部通知。
-- 保留来源计划及其流程、供方计划日志、流程配置、编号规则、主键序列和附件原文件。
-- 不生成永久备份表；事务内失败回滚，提交后只能从执行前的库外备份恢复。

BEGIN;
SET LOCAL lock_timeout = '5s';
SET LOCAL statement_timeout = '60s';

-- 锁定后冻结目标，预览、更新、删除和残留检查使用同一集合。
LOCK TABLE sf_witness_notice, sf_internal_witness_plan, sf_supplier_witness_plan,
    sf_supplier_witness_plan_log, sys_workflow_instance, sys_workflow_task,
    sys_workflow_log, sys_workflow_message, sys_workflow_message_recipient,
    sys_business_notification, sys_mail_task, sys_mail_attempt
    IN SHARE ROW EXCLUSIVE MODE;

SELECT current_database() AS cleanup_database, clock_timestamp() AS cleanup_started_at;

CREATE TEMP TABLE tmp_wn_cleanup_notices ON COMMIT DROP AS
SELECT notice_id AS id, internal_plan_id, supplier_plan_id FROM sf_witness_notice;
ALTER TABLE tmp_wn_cleanup_notices ADD PRIMARY KEY (id);

CREATE TEMP TABLE tmp_wn_cleanup_internal ON COMMIT DROP AS
SELECT plan_id AS id FROM sf_internal_witness_plan
 WHERE plan_id IN (SELECT internal_plan_id FROM tmp_wn_cleanup_notices)
    OR linked_notice_no IS NOT NULL OR witness_notice_date IS NOT NULL OR plan_status IN (3, 4, 5);
ALTER TABLE tmp_wn_cleanup_internal ADD PRIMARY KEY (id);

CREATE TEMP TABLE tmp_wn_cleanup_supplier ON COMMIT DROP AS
SELECT plan_id AS id FROM sf_supplier_witness_plan
 WHERE plan_id IN (SELECT supplier_plan_id FROM tmp_wn_cleanup_notices)
    OR current_notice_id IS NOT NULL OR current_notice_no IS NOT NULL OR plan_status IN (3, 4, 5);
ALTER TABLE tmp_wn_cleanup_supplier ADD PRIMARY KEY (id);

CREATE TEMP TABLE tmp_wn_cleanup_instances ON COMMIT DROP AS
SELECT instance_id AS id FROM sys_workflow_instance WHERE form_key = 4;
ALTER TABLE tmp_wn_cleanup_instances ADD PRIMARY KEY (id);

CREATE TEMP TABLE tmp_wn_cleanup_tasks ON COMMIT DROP AS
SELECT task_id AS id FROM sys_workflow_task
 WHERE form_key = 4 OR instance_id IN (SELECT id FROM tmp_wn_cleanup_instances);
ALTER TABLE tmp_wn_cleanup_tasks ADD PRIMARY KEY (id);

CREATE TEMP TABLE tmp_wn_cleanup_messages ON COMMIT DROP AS
SELECT message_id AS id FROM sys_workflow_message
 WHERE form_key = 4 OR instance_id IN (SELECT id FROM tmp_wn_cleanup_instances);
ALTER TABLE tmp_wn_cleanup_messages ADD PRIMARY KEY (id);

CREATE TEMP TABLE tmp_wn_cleanup_recipients ON COMMIT DROP AS
SELECT recipient_id AS id FROM sys_workflow_message_recipient
 WHERE instance_id IN (SELECT id FROM tmp_wn_cleanup_instances)
    OR message_id IN (SELECT id FROM tmp_wn_cleanup_messages);
ALTER TABLE tmp_wn_cleanup_recipients ADD PRIMARY KEY (id);

CREATE TEMP TABLE tmp_wn_cleanup_notifications ON COMMIT DROP AS
SELECT notification_id AS id FROM sys_business_notification WHERE form_key = 4;
ALTER TABLE tmp_wn_cleanup_notifications ADD PRIMARY KEY (id);

CREATE TEMP TABLE tmp_wn_cleanup_mails ON COMMIT DROP AS
SELECT mail_id AS id FROM sys_mail_task
 WHERE form_key = 4 OR instance_id IN (SELECT id FROM tmp_wn_cleanup_instances)
    OR (source_type = 0 AND source_id IN (SELECT id FROM tmp_wn_cleanup_tasks))
    OR (source_type = 1 AND source_id IN (SELECT id FROM tmp_wn_cleanup_notifications))
    OR (source_type = 2 AND source_id IN (SELECT id FROM tmp_wn_cleanup_recipients));
ALTER TABLE tmp_wn_cleanup_mails ADD PRIMARY KEY (id);

SELECT 'sf_witness_notice' AS table_name, count(*) AS target_count FROM tmp_wn_cleanup_notices
UNION ALL SELECT 'sys_workflow_instance', count(*) FROM tmp_wn_cleanup_instances
UNION ALL SELECT 'sys_workflow_task', count(*) FROM tmp_wn_cleanup_tasks
UNION ALL SELECT 'sys_workflow_message', count(*) FROM tmp_wn_cleanup_messages
UNION ALL SELECT 'sys_workflow_message_recipient', count(*) FROM tmp_wn_cleanup_recipients
UNION ALL SELECT 'sys_business_notification', count(*) FROM tmp_wn_cleanup_notifications
UNION ALL SELECT 'sys_mail_task', count(*) FROM tmp_wn_cleanup_mails
UNION ALL SELECT 'sys_mail_attempt', count(*) FROM sys_mail_attempt WHERE mail_id IN (SELECT id FROM tmp_wn_cleanup_mails)
UNION ALL SELECT 'sys_workflow_log', count(*) FROM sys_workflow_log
 WHERE form_key = 4 OR instance_id IN (SELECT id FROM tmp_wn_cleanup_instances)
    OR task_id IN (SELECT id FROM tmp_wn_cleanup_tasks)
UNION ALL SELECT 'sf_internal_witness_plan (update)', count(*) FROM tmp_wn_cleanup_internal
UNION ALL SELECT 'sf_supplier_witness_plan (update)', count(*) FROM tmp_wn_cleanup_supplier
UNION ALL SELECT 'sf_supplier_witness_plan_log (unlink)', count(*) FROM sf_supplier_witness_plan_log WHERE notice_id IS NOT NULL
ORDER BY table_name;

-- 只解除通知回写关联；厂内手工关闭和下达阶段保持原状态，3/4/5 恢复待发通知单(2)。
UPDATE sf_internal_witness_plan
 SET linked_notice_no = NULL, witness_notice_date = NULL,
     plan_status = CASE WHEN plan_status IN (3, 4, 5) THEN 2 ELSE plan_status END,
     update_time = date_trunc('second', clock_timestamp())::timestamp
 WHERE plan_id IN (SELECT id FROM tmp_wn_cleanup_internal);

-- 与供方通知失效逻辑一致：释放通知锁、清空通知执行结果，不重置递增的版本号。
UPDATE sf_supplier_witness_plan
 SET current_notice_id = NULL, current_notice_no = NULL, actual_witness_date = NULL,
     witness_result = 0, exception_note = NULL, plan_status = 2,
     update_time = date_trunc('second', clock_timestamp())::timestamp
 WHERE plan_id IN (SELECT id FROM tmp_wn_cleanup_supplier);

-- 来源计划日志是计划历史资产，只解除通知引用，不删除日志或伪造业务操作人。
UPDATE sf_supplier_witness_plan_log SET notice_id = NULL, notice_version = NULL WHERE notice_id IS NOT NULL;

-- 子表先于主表删除；仅按 form_key 和冻结的关联主键定位，不能按裸业务 ID 扩散到其它菜单。
DELETE FROM sys_mail_attempt WHERE mail_id IN (SELECT id FROM tmp_wn_cleanup_mails);
DELETE FROM sys_mail_task WHERE mail_id IN (SELECT id FROM tmp_wn_cleanup_mails);
DELETE FROM sys_business_notification WHERE notification_id IN (SELECT id FROM tmp_wn_cleanup_notifications);
DELETE FROM sys_workflow_message_recipient WHERE recipient_id IN (SELECT id FROM tmp_wn_cleanup_recipients);
DELETE FROM sys_workflow_message WHERE message_id IN (SELECT id FROM tmp_wn_cleanup_messages);
DELETE FROM sys_workflow_log
 WHERE form_key = 4 OR instance_id IN (SELECT id FROM tmp_wn_cleanup_instances)
    OR task_id IN (SELECT id FROM tmp_wn_cleanup_tasks);
DELETE FROM sys_workflow_task WHERE task_id IN (SELECT id FROM tmp_wn_cleanup_tasks);
DELETE FROM sys_workflow_instance WHERE instance_id IN (SELECT id FROM tmp_wn_cleanup_instances);
DELETE FROM sf_witness_notice WHERE notice_id IN (SELECT id FROM tmp_wn_cleanup_notices);

-- 任一目标或来源关联残留则禁止提交；不会重置其它业务的状态、流程及主键序列。
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM sf_witness_notice)
       OR EXISTS (SELECT 1 FROM sys_workflow_instance WHERE form_key = 4)
       OR EXISTS (SELECT 1 FROM sys_workflow_task WHERE form_key = 4 OR task_id IN (SELECT id FROM tmp_wn_cleanup_tasks))
       OR EXISTS (SELECT 1 FROM sys_workflow_log WHERE form_key = 4
            OR instance_id IN (SELECT id FROM tmp_wn_cleanup_instances) OR task_id IN (SELECT id FROM tmp_wn_cleanup_tasks))
       OR EXISTS (SELECT 1 FROM sys_workflow_message WHERE message_id IN (SELECT id FROM tmp_wn_cleanup_messages))
       OR EXISTS (SELECT 1 FROM sys_workflow_message_recipient WHERE recipient_id IN (SELECT id FROM tmp_wn_cleanup_recipients))
       OR EXISTS (SELECT 1 FROM sys_business_notification WHERE notification_id IN (SELECT id FROM tmp_wn_cleanup_notifications))
       OR EXISTS (SELECT 1 FROM sys_mail_task WHERE mail_id IN (SELECT id FROM tmp_wn_cleanup_mails))
       OR EXISTS (SELECT 1 FROM sys_mail_attempt WHERE mail_id IN (SELECT id FROM tmp_wn_cleanup_mails))
       OR EXISTS (SELECT 1 FROM sf_internal_witness_plan WHERE plan_id IN (SELECT id FROM tmp_wn_cleanup_internal)
            AND (linked_notice_no IS NOT NULL OR witness_notice_date IS NOT NULL OR plan_status IN (3, 4, 5)))
       OR EXISTS (SELECT 1 FROM sf_supplier_witness_plan WHERE plan_id IN (SELECT id FROM tmp_wn_cleanup_supplier)
            AND (current_notice_id IS NOT NULL OR current_notice_no IS NOT NULL OR actual_witness_date IS NOT NULL
                OR witness_result IS DISTINCT FROM 0 OR plan_status IS DISTINCT FROM 2))
       OR EXISTS (SELECT 1 FROM sf_supplier_witness_plan_log WHERE notice_id IS NOT NULL) THEN
        RAISE EXCEPTION '见证通知物理清理或来源关联解除不完整，事务已回滚';
    END IF;
END $$;

SELECT current_database() AS cleanup_database, '见证通知清理及来源关联核验通过' AS cleanup_result;
COMMIT;
