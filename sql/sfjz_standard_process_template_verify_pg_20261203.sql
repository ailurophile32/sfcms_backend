-- 只读核验，保留为正式迁移资产。
SELECT current_database() AS database_name, current_schema() AS schema_name, inet_server_addr() AS server_address;
SELECT column_name,data_type,character_maximum_length,numeric_precision,numeric_scale,is_nullable,column_default
FROM information_schema.columns WHERE table_schema='public' AND table_name='sf_standard_process_template' ORDER BY ordinal_position;
SELECT indexname,indexdef FROM pg_indexes WHERE schemaname='public' AND tablename='sf_standard_process_template';
SELECT menu_id,parent_id,menu_name,order_num,path,component,perms FROM public.sys_menu
WHERE perms LIKE 'basicSettings:standardProcessTemplate:%' ORDER BY menu_id;
SELECT count(*) AS ordinary_role_grants FROM public.sys_role_menu rm JOIN public.sys_menu m USING(menu_id)
WHERE m.perms LIKE 'basicSettings:standardProcessTemplate:%';
SELECT count(*) AS total_rows,count(*) FILTER (WHERE del_flag='0') AS active_rows FROM public.sf_standard_process_template;
