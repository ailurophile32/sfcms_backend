SELECT current_database(),current_schema();
SELECT column_name,is_nullable,data_type,numeric_precision,numeric_scale,column_default
FROM information_schema.columns
WHERE table_schema='public' AND table_name='sf_standard_process_template' AND column_name='standard_cycle';
SELECT count(*) AS total_rows,count(*) FILTER (WHERE standard_cycle IS NULL) AS empty_cycles
FROM public.sf_standard_process_template;
SELECT pg_get_constraintdef(oid) FROM pg_constraint
WHERE conrelid='public.sf_standard_process_template'::regclass AND contype='c';
