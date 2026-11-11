-- 只读；升级前后均可执行。输出用于核对当前实际连接，不预设目标数据库。
SELECT current_database(), inet_server_addr(), inet_server_port(), current_user;
SELECT column_name, data_type, is_nullable, column_default
FROM information_schema.columns WHERE table_schema='public' AND table_name='sys_workflow_task'
  AND column_name IN ('task_id','instance_id','node_round','record_type','assignee_user_id','notice_kind','rca_analysis_batch_id');
SELECT indexname, indexdef FROM pg_indexes
WHERE schemaname='public' AND tablename='sys_workflow_task' AND indexname='uk_sys_workflow_task_user';
-- 升级后应包含 bigint NOT NULL DEFAULT 0 的批次列，唯一索引末尾包含该列。
-- 历史数据不批量迁移；首次读写兼容单批 0，后续批次 ID 为正数。
