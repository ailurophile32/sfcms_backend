\set ON_ERROR_STOP on
\if :{?batch}
\else
\set batch 0
\endif
\if :{?system_id}
\else
\set system_id ''
\endif
\if :{?database_oid}
\else
\set database_oid ''
\endif

BEGIN;
SET LOCAL search_path = pg_catalog, public;
SET LOCAL lock_timeout = '5s';
SET LOCAL statement_timeout = '45s';
SET LOCAL TIME ZONE 'Asia/Shanghai';

CREATE TEMP TABLE sfjz_patch_scope ON COMMIT DROP AS
SELECT current_database() AS database_name, (pg_control_system()).system_identifier::text AS system_id,
       (SELECT oid::text FROM pg_database WHERE datname=current_database()) AS database_oid,
       :'batch' AS batch, current_user::text AS operator;

DO $$
DECLARE s record;
BEGIN
    SELECT * INTO STRICT s FROM pg_temp.sfjz_patch_scope;
    IF s.database_name <> 'sfjzcms_temp' OR current_setting('server_version_num')::integer < 180000
       OR current_setting('server_encoding') <> 'UTF8' OR s.batch NOT IN ('1','2','3','4') THEN
        RAISE EXCEPTION '目标库、版本、编码或批次不符合本次补更范围';
    END IF;
    IF NOT pg_try_advisory_xact_lock(8061108, 1) THEN
        RAISE EXCEPTION '目标库已有补更事务';
    END IF;
    IF EXISTS (SELECT 1 FROM pg_stat_activity WHERE datname = current_database()
               AND backend_type = 'client backend' AND pid <> pg_backend_pid()) THEN
        RAISE EXCEPTION '目标库仍有其他客户端连接，请完成停写后重试';
    END IF;
END $$;

SELECT system_id = :'system_id' AND database_oid = :'database_oid' AS sfjz_identity_ok
FROM pg_temp.sfjz_patch_scope \gset
\if :sfjz_identity_ok
\else
DO $$ BEGIN RAISE EXCEPTION '集群标识或目标库 OID 不匹配'; END $$;
\endif

CREATE TEMP TABLE sfjz_patch_tables (
    rel regclass PRIMARY KEY,
    pk text NOT NULL,
    fields text[] NOT NULL,
    ignored_for_hash text[] NOT NULL DEFAULT '{}'
) ON COMMIT DROP;

SELECT batch='1' AS sfjz_b1, batch='2' AS sfjz_b2, batch='3' AS sfjz_b3, batch='4' AS sfjz_b4
FROM pg_temp.sfjz_patch_scope \gset

\if :sfjz_b1
LOCK TABLE sfjz_migration.state IN SHARE ROW EXCLUSIVE MODE;
INSERT INTO sfjz_patch_tables VALUES ('sfjz_migration.state', 'id', '{}', '{}');
\elif :sfjz_b2
LOCK TABLE sys_menu, sys_role_menu, sys_form_code, sf_dict_type, sf_dict_data, sys_workflow_config,
           sys_table_column_default, sys_table_form_field_default, sys_notification_rule,
           sys_mail_template IN SHARE ROW EXCLUSIVE MODE;
INSERT INTO sfjz_patch_tables VALUES
    ('public.sys_menu', 'menu_id', '{menu_name,update_by,update_user_id,update_time}', '{}'),
    ('public.sys_form_code', 'rule_id', '{rule_name,prefix,template,update_by,update_user_id,update_time}',
     '{current_seq,current_period}'),
    ('public.sf_dict_data', 'dict_code', '{dict_label,update_by,update_user_id,update_time}', '{}'),
    ('public.sys_workflow_config', 'config_id', '{flow_name,update_by,update_user_id,update_time}', '{}'),
    ('public.sys_table_column_default', 'id', '{display_name,update_by,update_user_id,update_time}', '{}'),
    ('public.sys_table_form_field_default', 'id', '{add_props_json,edit_props_json,update_by,update_user_id,update_time}', '{}'),
    ('public.sys_notification_rule', 'rule_id', '{rule_name,update_by,update_user_id,update_time}', '{}'),
    ('public.sys_mail_template', 'template_id',
     '{subject_template,body_template,default_subject,default_body,update_by,update_user_id,update_time}', '{}');
\elif :sfjz_b3
LOCK TABLE sf_dispatch_plan, sf_dispatch_import_log, sf_component_plan, sf_supervision_agreement,
           sf_dispatch_plan_detail, sf_internal_witness_plan, sf_witness_notice, sys_workflow_instance
    IN SHARE ROW EXCLUSIVE MODE;
INSERT INTO sfjz_patch_tables VALUES
    ('public.sf_dispatch_plan', 'plan_id', '{imported_flag,update_by,update_user_id,update_time}', '{}'),
    ('public.sf_component_plan', 'plan_id', '{imported_flag,update_by,update_user_id,update_time}', '{}'),
    ('public.sf_supervision_agreement', 'agreement_id', '{decompose_status,update_by,update_user_id,update_time}', '{}'),
    ('public.sf_witness_notice', 'notice_id', '{stage,progress,update_by,update_user_id,update_time}', '{}');
\elif :sfjz_b4
LOCK TABLE sys_workflow_config, sys_workflow_config_snapshot, sys_workflow_instance IN SHARE ROW EXCLUSIVE MODE;
INSERT INTO sfjz_patch_tables VALUES
    ('public.sys_workflow_config', 'config_id', '{config_json,version,config_fingerprint,update_by,update_user_id,update_time}', '{}');
\endif

CREATE TEMP TABLE sfjz_patch_before (
    rel regclass NOT NULL, id text NOT NULL, row_data jsonb NOT NULL, PRIMARY KEY (rel,id)
) ON COMMIT DROP;
CREATE TEMP TABLE sfjz_patch_after (LIKE sfjz_patch_before INCLUDING ALL) ON COMMIT DROP;

CREATE FUNCTION pg_temp.sfjz_capture(dest regclass)
RETURNS void LANGUAGE plpgsql AS $$
DECLARE t record;
BEGIN
    FOR t IN SELECT * FROM pg_temp.sfjz_patch_tables LOOP
        EXECUTE format('INSERT INTO %s SELECT $1, %I::text, to_jsonb(t) FROM %s t',
                       dest, t.pk, t.rel) USING t.rel;
    END LOOP;
END $$;

CREATE TEMP TABLE sfjz_patch_backup (
    manifest jsonb NOT NULL CHECK (jsonb_typeof(manifest)='object')
) ON COMMIT DROP;
CREATE TEMP TABLE sfjz_patch_acl (
    ordinal bigint GENERATED ALWAYS AS IDENTITY,
    grant_sql text NOT NULL, revoke_sql text NOT NULL
) ON COMMIT DROP;
