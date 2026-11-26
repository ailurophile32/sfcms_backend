-- PostgreSQL 回滚脚本：逻辑删除工作联系单发起通知（邮件类型 17）模板。
-- 仅在需要回退且确认不再使用类型 17 时执行；已产生的 sys_mail_task 与 sys_workflow_task 历史保留不删除。
BEGIN;

UPDATE sys_mail_template
SET del_flag = CAST(template_id AS text),
    update_by = 'rollback',
    update_time = date_trunc('second', clock_timestamp())::timestamp
WHERE mail_type = 17
  AND del_flag = '0';

COMMIT;

-- 核验：未删除的类型 17 模板应为 0 条。
SELECT current_database() AS database_name, count(*) AS active_template_count
FROM sys_mail_template
WHERE mail_type = 17 AND del_flag = '0';
