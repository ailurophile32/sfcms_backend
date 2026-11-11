\set batch 1
\ir common.sql

\if :{?restore_sha256}
\else
\set restore_sha256 ''
\endif
\if :{?evidence_ref}
\else
\set evidence_ref ''
\endif
\if :{?verified_at}
\else
\set verified_at ''
\endif
\if :{?rollback_dir}
\else
\set rollback_dir ''
\endif

CREATE TEMP TABLE sfjz_restore_input ON COMMIT DROP AS
SELECT :'restore_sha256' AS digest, nullif(btrim(:'evidence_ref'),'') AS evidence_ref,
       nullif(:'verified_at','')::timestamptz AS verified_at;

DO $$
DECLARE e record;
BEGIN
    SELECT * INTO STRICT e FROM pg_temp.sfjz_restore_input;
    IF e.digest !~ '^[0-9a-f]{64}$' OR e.evidence_ref IS NULL OR e.verified_at IS NULL
       OR e.verified_at > clock_timestamp() THEN
        RAISE EXCEPTION '须提供已审核的当前库恢复 SHA-256、核验记录及时间';
    END IF;
    IF EXISTS (SELECT 1 FROM sfjz_migration.state) OR
       to_regclass('sfjz_migration.restore_verification') IS NOT NULL THEN
        RAISE EXCEPTION '已有核验状态，须核对已有记录及原回滚清单';
    END IF;
END $$;

SELECT (:'rollback_dir' ~ '^([A-Za-z]:)?/' AND :'rollback_dir' NOT IN ('/','//')) AS sfjz_rollback_dir_valid \gset
\if :sfjz_rollback_dir_valid
\else
DO $$ BEGIN RAISE EXCEPTION '需指定受限客户端绝对目录 rollback_dir'; END $$;
\endif

CREATE TEMP TABLE sfjz_patch_settings (name text PRIMARY KEY, old_value text, new_value text NOT NULL)
ON COMMIT DROP;
\ir application-access.sql

CREATE TABLE sfjz_migration.restore_verification (
    id integer PRIMARY KEY CHECK (id=1),
    database_name text NOT NULL CHECK (database_name='sfjzcms_temp'),
    system_identifier text NOT NULL,
    database_oid oid NOT NULL,
    snapshot_sha256 text NOT NULL CHECK (snapshot_sha256 COLLATE "C" ~ '^[0-9a-f]{64}$'),
    evidence_ref text NOT NULL CHECK (length(btrim(evidence_ref))>0),
    verified_at timestamptz NOT NULL
);

INSERT INTO sfjz_migration.restore_verification
    (id,database_name,system_identifier,database_oid,snapshot_sha256,evidence_ref,verified_at)
SELECT 1,s.database_name,s.system_id,s.database_oid::oid,e.digest,e.evidence_ref,e.verified_at
FROM pg_temp.sfjz_patch_scope s CROSS JOIN pg_temp.sfjz_restore_input e;

GRANT SELECT ON sfjz_migration.restore_verification TO sfjzcms_app;

DO $$
BEGIN
    IF has_schema_privilege('sfjzcms_app','sfjz_migration','CREATE')
       OR has_table_privilege('sfjzcms_app','sfjz_migration.restore_verification','INSERT,UPDATE,DELETE,TRUNCATE,TRIGGER')
       OR has_table_privilege('sfjzcms_app','sfjz_migration.state','INSERT,UPDATE,DELETE,TRUNCATE,TRIGGER') THEN
        RAISE EXCEPTION '应用角色须对两类核验记录只读，请检查已有授权';
    END IF;
END $$;

INSERT INTO sfjz_patch_backup(manifest)
SELECT jsonb_build_object(
    'scope',to_jsonb(s),
    'rows','[]'::jsonb,
    'revoke',coalesce((SELECT jsonb_agg(revoke_sql ORDER BY ordinal DESC) FROM pg_temp.sfjz_patch_acl),'[]'::jsonb),
    'role_settings',coalesce((SELECT jsonb_agg(to_jsonb(r) ORDER BY name) FROM pg_temp.sfjz_patch_settings r),'[]'::jsonb),
    'restore_verification',jsonb_build_object('row',to_jsonb(v),'acl',c.relacl::text,'owner',pg_get_userbyid(c.relowner))
)
FROM pg_temp.sfjz_patch_scope s CROSS JOIN sfjz_migration.restore_verification v
JOIN pg_class c ON c.oid='sfjz_migration.restore_verification'::regclass;

SELECT rtrim(:'rollback_dir','/') || '/sfjzcms_temp-startup-' || gen_random_uuid()::text ||
       '.undo.sql' AS sfjz_undo_path \gset
\pset format unaligned
\pset tuples_only on
SELECT format('INSERT INTO pg_temp.sfjz_patch_backup(manifest) VALUES (%L::jsonb);',manifest::text)
FROM pg_temp.sfjz_patch_backup \g :sfjz_undo_path
SELECT jsonb_build_object('restore_records',1,'grants',jsonb_array_length(manifest->'revoke')+1,
                         'role_settings',jsonb_array_length(manifest->'role_settings'),
                         'rollback_file',:'sfjz_undo_path')
FROM pg_temp.sfjz_patch_backup;
COMMIT;
