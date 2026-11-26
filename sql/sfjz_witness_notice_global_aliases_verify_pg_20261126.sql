-- 只读核验；未在目标数据库执行本文件不得宣称迁移已生效。
BEGIN TRANSACTION READ ONLY;
SELECT current_database() AS target_database, current_schema() AS target_schema;
SELECT column_name, data_type, character_maximum_length, is_nullable, column_default
FROM information_schema.columns
WHERE table_schema = current_schema() AND table_name = 'sf_witness_notice_export_alias_config'
ORDER BY ordinal_position;
SELECT conname, pg_get_constraintdef(oid) AS definition
FROM pg_constraint WHERE conrelid = 'sf_witness_notice_export_alias_config'::regclass;
SELECT template_type, version, create_user_id, update_user_id, update_time,
       alias_count
FROM (SELECT template_type, version, create_user_id, update_user_id, update_time,
             (SELECT count(*) FROM jsonb_object_keys(aliases_json)) AS alias_count
      FROM sf_witness_notice_export_alias_config WHERE del_flag = '0') c
ORDER BY template_type;
SELECT template_type FROM sf_witness_notice_export_alias_config
WHERE template_type NOT IN (0, 1, 2) OR version < 0 OR jsonb_typeof(aliases_json) <> 'object';
COMMIT;
