-- 只读核验；确认连接目标与DDL契约，不据此自动执行迁移。
SELECT current_database(), inet_server_addr(), inet_server_port();
SELECT column_name, data_type, is_nullable, column_default
FROM information_schema.columns
WHERE table_schema = 'public' AND table_name = 'sf_work_area_quality_user'
ORDER BY ordinal_position;
SELECT indexname, indexdef FROM pg_indexes
WHERE schemaname = 'public' AND tablename = 'sf_work_area_quality_user';
SELECT q.* FROM public.sf_work_area_quality_user q
LEFT JOIN public.sf_work_area_staff w ON w.config_id = q.config_id
LEFT JOIN public.sys_user u ON u.user_id = q.user_id
WHERE w.config_id IS NULL OR u.user_id IS NULL;
EXPLAIN SELECT q.user_id FROM public.sf_work_area_staff w
JOIN public.sf_work_area_quality_user q ON q.config_id = w.config_id
JOIN public.sys_user u ON u.user_id = q.user_id
WHERE w.work_area = '<替换为实际工区编码>' AND w.del_flag = '0' AND w.status = '0'
  AND u.del_flag = '0' AND u.status = '0' AND u.active_flag = 'Y';
