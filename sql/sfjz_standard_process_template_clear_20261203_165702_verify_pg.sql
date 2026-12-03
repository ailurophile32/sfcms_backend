DO $$ BEGIN IF current_database()<>'sfjzcms_dev' OR current_schema()<>'public' THEN RAISE EXCEPTION 'Target must be sfjzcms_dev.public'; END IF; END $$;
SELECT count(*) AS active_rows FROM public.sf_standard_process_template WHERE del_flag='0';
SELECT count(*) AS cleared_rows FROM public.sf_standard_process_template WHERE update_by='codex-clear-20261203_165702' AND del_flag=template_id::text;
