-- PostgreSQL：仅交付。代码回退时配套执行；先核定原执行目标及备份表。
-- 只恢复本迁移配置和列标题，新版发布快照软删除留痕；已启动实例继续使用各自冻结快照。
-- 迁移后配置/列/新版快照若被再次修改，整笔回滚拒绝，须人工评审差异。
BEGIN;
SET LOCAL lock_timeout = '5s';
SET LOCAL statement_timeout = '30s';
SET LOCAL search_path = pg_catalog, public;
LOCK TABLE sys_workflow_config, sys_workflow_config_snapshot, sys_table_column_default,
           public.rca_node_fields_20261111_backup IN SHARE ROW EXCLUSIVE MODE;
DO $$
DECLARE b record; actual jsonb;
BEGIN
    FOR b IN SELECT * FROM public.rca_node_fields_20261111_backup WHERE applied
             ORDER BY kind, row_id FOR UPDATE LOOP
        CASE b.kind
        WHEN 'config' THEN
            SELECT to_jsonb(t) INTO actual FROM sys_workflow_config t WHERE config_id = b.row_id;
        WHEN 'snapshot' THEN
            SELECT to_jsonb(t) INTO actual FROM sys_workflow_config_snapshot t WHERE snapshot_id = b.row_id;
        WHEN 'column' THEN
            SELECT to_jsonb(t) INTO actual FROM sys_table_column_default t WHERE id = b.row_id;
        ELSE RAISE EXCEPTION '未知备份类型：%', b.kind;
        END CASE;
        IF actual IS DISTINCT FROM b.after_row THEN
            RAISE EXCEPTION '迁移后记录被修改或删除，回滚中止：% / %', b.kind, b.row_id;
        END IF;
        CASE b.kind
        WHEN 'config' THEN
            UPDATE sys_workflow_config SET config_json = b.before_row->>'config_json',
                version = b.before_row->>'version', config_fingerprint = b.before_row->>'config_fingerprint',
                update_by = b.before_row->>'update_by', update_time = (b.before_row->>'update_time')::timestamp
            WHERE config_id = b.row_id;
        WHEN 'snapshot' THEN
            UPDATE sys_workflow_config_snapshot SET del_flag = snapshot_id::text WHERE snapshot_id = b.row_id;
        WHEN 'column' THEN
            UPDATE sys_table_column_default SET display_name = b.before_row->>'display_name' WHERE id = b.row_id;
        END CASE;
        UPDATE public.rca_node_fields_20261111_backup SET applied = false WHERE kind = b.kind AND row_id = b.row_id;
    END LOOP;
END $$;
SELECT current_database() AS target_database, kind, count(*) AS restored_rows
FROM public.rca_node_fields_20261111_backup WHERE NOT applied GROUP BY kind ORDER BY kind;
COMMIT;
