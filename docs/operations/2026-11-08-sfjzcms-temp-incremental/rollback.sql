\ir common.sql

-- 只加载该批正向 SQL 生成并受限保存的清单。
\if :{?rollback_file}
\else
DO $$ BEGIN RAISE EXCEPTION '需指定该批原始回滚清单 rollback_file'; END $$;
\endif
\i :rollback_file

DO $$
DECLARE
    b jsonb;
    restore_evidence jsonb;
    current_evidence jsonb;
    c record;
    t record;
    actual_hash text;
    set_columns text;
    setting_now text;
    statement text;
    restore_failed boolean;
BEGIN
    SELECT manifest INTO STRICT b FROM pg_temp.sfjz_patch_backup;
    IF b->'scope' IS DISTINCT FROM (SELECT to_jsonb(s) FROM pg_temp.sfjz_patch_scope s)
       OR jsonb_typeof(b->'rows') IS DISTINCT FROM 'array'
       OR jsonb_typeof(b->'role_settings') IS DISTINCT FROM 'array'
       OR jsonb_typeof(b->'revoke') IS DISTINCT FROM 'array' THEN
        RAISE EXCEPTION '回滚清单与当前库、批次或执行账号不匹配';
    END IF;

    IF b ? 'restore_verification' THEN
        restore_evidence := b->'restore_verification';
        IF b#>>'{scope,batch}'<>'1' OR b->'rows'<>'[]'::jsonb
           OR to_regclass('sfjz_migration.restore_verification') IS NULL THEN
            RAISE EXCEPTION '恢复核验回滚清单或数据库状态不匹配';
        END IF;
        LOCK TABLE sfjz_migration.restore_verification IN ACCESS EXCLUSIVE MODE;
        SELECT jsonb_build_object('row',to_jsonb(v),'acl',p.relacl::text,'owner',pg_get_userbyid(p.relowner))
          INTO current_evidence
          FROM sfjz_migration.restore_verification v
          JOIN pg_class p ON p.oid='sfjz_migration.restore_verification'::regclass;
        IF current_evidence IS DISTINCT FROM restore_evidence THEN
            RAISE EXCEPTION '恢复核验记录或授权已修改，请核对后定向回退';
        END IF;
    END IF;

    FOR c IN SELECT * FROM jsonb_to_recordset(b->'rows') AS r(
                  table_name text, id text, inserted boolean, before_values jsonb, after_hash text)
              ORDER BY inserted, table_name, id::bigint DESC LOOP
        SELECT * INTO STRICT t FROM pg_temp.sfjz_patch_tables WHERE rel=to_regclass(c.table_name);
        IF c.id IS NULL OR c.inserted IS NULL OR c.after_hash IS NULL THEN
            RAISE EXCEPTION '回滚清单包含不完整的变更记录';
        END IF;
        EXECUTE format('SELECT sha256(convert_to((to_jsonb(r)-$2)::text,''UTF8''))::text FROM %s r WHERE %I::text=$1',
                       t.rel,t.pk) INTO actual_hash USING c.id,t.ignored_for_hash;
        IF actual_hash IS DISTINCT FROM c.after_hash THEN
            RAISE EXCEPTION '回滚停止，%.% 已发生后续修改或流程已发布',c.table_name,c.id;
        END IF;

        IF c.inserted THEN
            IF t.rel='public.sys_menu'::regclass THEN
                IF EXISTS (SELECT 1 FROM sys_role_menu WHERE menu_id=c.id::bigint)
                   OR EXISTS (SELECT 1 FROM sys_menu WHERE parent_id=c.id::bigint) THEN
                    RAISE EXCEPTION '菜单 % 已被引用，请先确认新增授权或子菜单的处置方式',c.id;
                END IF;
            ELSIF t.rel='public.sys_mail_template'::regclass THEN
                IF EXISTS (SELECT 1 FROM sys_mail_task WHERE mail_type=15) THEN
                    RAISE EXCEPTION '邮件模板 15 已关联任务，请保留模板并评审定向回退';
                END IF;
            ELSIF t.rel<>'sfjz_migration.state'::regclass THEN
                RAISE EXCEPTION '回滚清单包含未知的新增记录';
            END IF;
            EXECUTE format('DELETE FROM %s WHERE %I::text=$1',t.rel,t.pk) USING c.id;
        ELSE
            IF jsonb_typeof(c.before_values) IS DISTINCT FROM 'object'
               OR EXISTS (SELECT 1 FROM jsonb_object_keys(c.before_values) f WHERE NOT f=ANY(t.fields)) THEN
                RAISE EXCEPTION '回滚清单包含范围外字段';
            END IF;
            SELECT string_agg(format('%1$I=old.%1$I',f),', ' ORDER BY f)
              INTO set_columns FROM jsonb_object_keys(c.before_values) f;
            IF set_columns IS NULL THEN
                RAISE EXCEPTION '回滚清单缺少旧值';
            END IF;
            EXECUTE format('UPDATE %s AS t SET %s FROM jsonb_populate_record(NULL::%s,$2) old WHERE t.%I::text=$1',
                           t.rel,set_columns,t.rel,t.pk) USING c.id,c.before_values;
            EXECUTE format('SELECT NOT EXISTS (SELECT 1 FROM %s t WHERE t.%I::text=$1 AND to_jsonb(t) @> $2)',
                           t.rel,t.pk) INTO STRICT restore_failed USING c.id,c.before_values;
            IF restore_failed THEN
                RAISE EXCEPTION '触发器阻止 %.% 精确恢复旧值，已回滚',c.table_name,c.id;
            END IF;
        END IF;
    END LOOP;

    IF b#>>'{scope,batch}'='1' THEN
        FOR c IN SELECT * FROM jsonb_to_recordset(b->'role_settings')
                 AS s(name text,old_value text,new_value text) LOOP
            IF c.name NOT IN ('timezone','default_transaction_isolation') THEN
                RAISE EXCEPTION '回滚清单包含未知的会话设置';
            END IF;
            SELECT split_part(p.setting,'=',2) INTO setting_now
            FROM pg_db_role_setting d CROSS JOIN LATERAL unnest(d.setconfig) p(setting)
            WHERE d.setdatabase=(SELECT oid FROM pg_database WHERE datname=current_database())
              AND d.setrole='sfjzcms_app'::regrole AND lower(split_part(p.setting,'=',1))=c.name;
            IF setting_now IS DISTINCT FROM c.new_value THEN
                RAISE EXCEPTION '角色会话设置 % 已发生后续修改',c.name;
            END IF;
            IF c.old_value IS NULL THEN
                EXECUTE format('ALTER ROLE sfjzcms_app IN DATABASE %I RESET %I',current_database(),c.name);
            ELSE
                EXECUTE format('ALTER ROLE sfjzcms_app IN DATABASE %I SET %I TO %L',current_database(),c.name,c.old_value);
            END IF;
        END LOOP;
        FOR statement IN SELECT jsonb_array_elements_text(b->'revoke') LOOP
            IF statement !~ '^REVOKE (USAGE|SELECT|INSERT|UPDATE|DELETE|EXECUTE) ON (SCHEMA|TABLE|SEQUENCE|ROUTINE) .+ FROM sfjzcms_app RESTRICT$' THEN
                RAISE EXCEPTION '回滚清单包含范围外授权';
            END IF;
            EXECUTE statement;
        END LOOP;
    ELSIF b->'role_settings'<>'[]'::jsonb OR b->'revoke'<>'[]'::jsonb THEN
        RAISE EXCEPTION '业务批次的回滚清单包含授权';
    END IF;
    IF restore_evidence IS NOT NULL THEN
        DROP TABLE sfjz_migration.restore_verification RESTRICT;
    END IF;
END $$;

SELECT jsonb_build_object('rollback_batch',manifest#>>'{scope,batch}',
                          'rows',jsonb_array_length(manifest->'rows'),
                          'grants',jsonb_array_length(manifest->'revoke'))
FROM pg_temp.sfjz_patch_backup;
COMMIT;
