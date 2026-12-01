SELECT current_database(), current_schema();
SELECT table_name, column_name, data_type, is_nullable
FROM information_schema.columns WHERE table_schema = current_schema()
AND ((table_name = 'sf_work_contact' AND column_name = 'involved_dept_head_json')
     OR table_name = 'sf_work_contact_dept_head_memory') ORDER BY table_name, ordinal_position;
SELECT pg_get_constraintdef(oid) FROM pg_constraint
WHERE conrelid = to_regclass('sf_work_contact_dept_head_memory') AND contype = 'p';
