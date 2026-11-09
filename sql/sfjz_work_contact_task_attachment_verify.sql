-- 核验实际连接、字段类型及空值规则；预期 text / YES / NULL，不迁移历史数据。
SELECT current_database(), current_schema();
SELECT column_name, data_type, is_nullable, column_default
FROM information_schema.columns
WHERE table_schema = 'public' AND table_name = 'sys_workflow_task' AND column_name = 'attachment_json';
SELECT task_id, instance_id, node_round, assignee_user_id, task_status, attachment_json
FROM public.sys_workflow_task
WHERE attachment_json IS NOT NULL
ORDER BY task_id DESC LIMIT 20;
