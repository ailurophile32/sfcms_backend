-- PostgreSQL：仅回滚 FIELD 显示名称升级实际修改的标题及占位提示。
-- 当前连接须加载升级输出的备份JSON；不删除配置、不重置布局或用户个人偏好。
BEGIN;
SET LOCAL lock_timeout = '5s';
LOCK TABLE sys_table_column_default, sys_table_form_field_default IN SHARE ROW EXCLUSIVE MODE;
DO $$
DECLARE
    backup jsonb := NULLIF(current_setting('sfjzcms.field_display_names_backup', true), '')::jsonb;
BEGIN
    IF backup IS NULL OR backup->>'migration' IS DISTINCT FROM 'field_display_names_20261030'
       OR backup->>'database' IS DISTINCT FROM current_database()
       OR jsonb_typeof(backup->'columns') IS DISTINCT FROM 'array'
       OR jsonb_typeof(backup->'forms') IS DISTINCT FROM 'array' THEN
        RAISE EXCEPTION '请加载本数据库显示名称升级的完整备份JSON';
    END IF;
    IF EXISTS (SELECT 1 FROM jsonb_to_recordset(backup->'columns') AS b(
            id bigint, table_name text, column_key text, before_name text, after_name text)
        LEFT JOIN sys_table_column_default c ON c.id = b.id AND c.table_name = b.table_name AND c.column_key = b.column_key
        WHERE c.id IS NULL OR (c.display_name IS DISTINCT FROM b.before_name AND c.display_name IS DISTINCT FROM b.after_name))
       OR EXISTS (SELECT 1 FROM jsonb_to_recordset(backup->'forms') AS b(
            id bigint, table_name text, column_key text, add_props_json jsonb, edit_props_json jsonb,
            after_add jsonb, after_edit jsonb)
        LEFT JOIN sys_table_form_field_default f ON f.id = b.id AND f.table_name = b.table_name AND f.column_key = b.column_key
        WHERE f.id IS NULL OR ((f.add_props_json, f.edit_props_json) IS DISTINCT FROM (b.add_props_json, b.edit_props_json)
            AND (f.add_props_json, f.edit_props_json) IS DISTINCT FROM (b.after_add, b.after_edit))) THEN
        RAISE EXCEPTION '配置已在升级后被修改或删除，拒绝覆盖，请先核对';
    END IF;
    UPDATE sys_table_column_default c SET display_name = b.before_name
    FROM jsonb_to_recordset(backup->'columns') AS b(id bigint, before_name text)
    WHERE c.id = b.id;
    UPDATE sys_table_form_field_default f SET add_props_json = b.add_props_json, edit_props_json = b.edit_props_json
    FROM jsonb_to_recordset(backup->'forms') AS b(id bigint, add_props_json jsonb, edit_props_json jsonb)
    WHERE f.id = b.id;
END $$;
COMMIT;
