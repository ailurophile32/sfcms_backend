DO $$ BEGIN IF current_database()<>'sfjzcms_dev' OR current_schema()<>'public' THEN RAISE EXCEPTION 'Target must be sfjzcms_dev.public'; END IF; END $$;
select count(*) remaining_orphans from public.sf_witness_point_template w where w.del_flag='0' and not exists(select 1 from public.sf_dict_data d join public.sf_dict_type t on t.dict_id=d.dict_id where t.dict_type='plan_process' and t.del_flag='0' and d.del_flag='0' and d.dict_value=w.plan_process_value);
select count(*) total,count(*) filter(where del_flag='0') active from public.sf_witness_point_template;
