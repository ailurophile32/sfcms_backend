-- 复用应用角色的权限差量、库级会话设置及启动结构断言。
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname='sfjzcms_app' AND rolcanlogin)
       OR EXISTS (SELECT 1 FROM pg_roles r WHERE pg_has_role('sfjzcms_app',r.oid,'MEMBER')
          AND (r.rolsuper OR r.rolcreaterole OR r.rolcreatedb OR r.rolreplication OR r.rolbypassrls))
       OR NOT has_database_privilege('sfjzcms_app',current_database(),'CONNECT') THEN
        RAISE EXCEPTION '应用角色或其 CONNECT/成员关系与授权前提不符';
    END IF;
    IF (SELECT count(*) FROM pg_class WHERE relnamespace='public'::regnamespace AND relkind='r')<>80
       OR (SELECT count(*) FROM pg_class WHERE relnamespace='public'::regnamespace AND relkind='S')<>62 THEN
        RAISE EXCEPTION '应用表或序列清单与本次核验不符';
    END IF;
    IF (SELECT count(*) FROM information_schema.columns WHERE table_schema='public' AND is_generated='ALWAYS'
          AND (table_name,column_name) IN (('sf_work_contact_dqt_source','active_upload_id'),
                                           ('sys_workflow_task','notice_kind'))) <> 2
       OR (SELECT count(*) FROM information_schema.columns WHERE table_schema='public' AND
          ((table_name,column_name) IN (('sf_internal_witness_plan','capacity_mw'),
              ('sf_witness_notice','source_product_type'),('sf_kb_document','plan_process'),
              ('sys_workflow_task','due_soon_time'),('sys_workflow_task','deadline_remind_stage'))
            OR (table_name IN ('sf_work_contact_attachment_receipt','sys_workflow_config_snapshot')
                AND column_name='del_flag' AND character_maximum_length>=20))) <> 7
       OR (SELECT count(*) FROM pg_indexes WHERE schemaname='public' AND tablename='sys_workflow_task'
          AND indexname IN ('idx_workflow_task_user_deadline','idx_workflow_task_refresh_due_soon',
                            'idx_workflow_task_refresh_due')) <> 3 THEN
        RAISE EXCEPTION '目标库不符合应用启动门禁的结构要求';
    END IF;
END $$;

WITH required AS (
    SELECT 'SCHEMA' AS kind, quote_ident(nspname) AS obj, 'USAGE' AS privilege,
           has_schema_privilege('sfjzcms_app',oid,'USAGE') AS allowed
    FROM pg_namespace WHERE nspname IN ('public','sfjz_migration')
    UNION ALL
    SELECT 'TABLE', format('public.%I',c.relname), v.privilege, has_table_privilege('sfjzcms_app',c.oid,v.privilege)
    FROM pg_class c CROSS JOIN (VALUES ('SELECT'),('INSERT'),('UPDATE'),('DELETE')) v(privilege)
    WHERE c.relnamespace='public'::regnamespace AND c.relkind='r'
    UNION ALL
    SELECT 'TABLE', 'sfjz_migration.state', 'SELECT', has_table_privilege('sfjzcms_app','sfjz_migration.state','SELECT')
    UNION ALL
    SELECT 'SEQUENCE', format('public.%I',c.relname), v.privilege, has_sequence_privilege('sfjzcms_app',c.oid,v.privilege)
    FROM pg_class c CROSS JOIN (VALUES ('USAGE'),('SELECT')) v(privilege)
    WHERE c.relnamespace='public'::regnamespace AND c.relkind='S'
    UNION ALL
    SELECT 'ROUTINE', p.oid::regprocedure::text, 'EXECUTE', has_function_privilege('sfjzcms_app',p.oid,'EXECUTE')
    FROM pg_proc p WHERE p.pronamespace='public'::regnamespace AND p.prokind IN ('f','p')
)
INSERT INTO sfjz_patch_acl(grant_sql,revoke_sql)
SELECT format('GRANT %s ON %s %s TO sfjzcms_app',privilege,kind,obj),
       format('REVOKE %s ON %s %s FROM sfjzcms_app RESTRICT',privilege,kind,obj)
FROM required WHERE NOT allowed ORDER BY kind,obj,privilege;

SELECT grant_sql FROM pg_temp.sfjz_patch_acl ORDER BY ordinal \gexec

INSERT INTO sfjz_patch_settings
SELECT v.name,
       (SELECT split_part(p.setting,'=',2) FROM pg_db_role_setting d CROSS JOIN LATERAL unnest(d.setconfig) p(setting)
        WHERE d.setdatabase=(SELECT oid FROM pg_database WHERE datname=current_database())
          AND d.setrole='sfjzcms_app'::regrole AND lower(split_part(p.setting,'=',1))=v.name),
       v.new_value
FROM (VALUES ('timezone','Asia/Shanghai'),('default_transaction_isolation','read committed')) v(name,new_value);
DELETE FROM pg_temp.sfjz_patch_settings WHERE old_value IS NOT DISTINCT FROM new_value;

SELECT format('ALTER ROLE sfjzcms_app IN DATABASE %I SET %I TO %L',current_database(),name,new_value)
FROM pg_temp.sfjz_patch_settings \gexec
