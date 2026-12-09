-- 只读核验。预期character varying、允许NULL、无默认值；行数和周期文本值与迁移前一致。
SELECT current_database(),current_schema(),inet_server_addr();
SELECT data_type,is_nullable,character_maximum_length,column_default
FROM information_schema.columns WHERE table_schema='public'
    AND table_name='sf_standard_process_template' AND column_name='standard_cycle';
SELECT count(*) total,count(*) FILTER(WHERE del_flag='0') active,
    md5(string_agg(md5((to_jsonb(t)||jsonb_build_object('standard_cycle',standard_cycle::varchar))::varchar),'' ORDER BY template_id)) fingerprint
FROM public.sf_standard_process_template t;
