-- PostgreSQL：仅恢复本迁移修改且之后未变更、未发布、未启动新流程的配置。
-- 必须与旧版应用代码成对回滚；不删除新业务数据，不回写历史快照。
BEGIN;
DO $$
DECLARE b record; current_row jsonb; old sys_workflow_config%ROWTYPE;
BEGIN
    IF current_setting('sfjzcms.target_database',true) IS DISTINCT FROM current_database() THEN
        RAISE EXCEPTION '请先核定目标库并设置 sfjzcms.target_database';
    END IF;
    FOR b IN SELECT * FROM public.rca_measure_plan_config_backup_20261111 WHERE applied FOR UPDATE LOOP
        SELECT to_jsonb(c) INTO current_row FROM sys_workflow_config c WHERE config_id=b.config_id FOR UPDATE;
        IF current_row IS DISTINCT FROM b.after_row THEN
            RAISE EXCEPTION '配置 % 在升级后已发生变化，禁止覆盖回滚',b.config_id;
        END IF;
        IF EXISTS (SELECT 1 FROM sys_workflow_config_snapshot s WHERE s.config_id=b.config_id
            AND s.config_snapshot::jsonb @> '{"nodes":[{"nodeCode":"MEASURE_PLAN"}]}'::jsonb)
           OR EXISTS (SELECT 1 FROM sys_workflow_instance i WHERE i.config_id=b.config_id
            AND i.config_snapshot::jsonb @> '{"nodes":[{"nodeCode":"MEASURE_PLAN"}]}'::jsonb) THEN
            RAISE EXCEPTION '配置 % 已发布或启动七节点流程，禁止自动回滚',b.config_id;
        END IF;
        SELECT * INTO old FROM jsonb_populate_record(NULL::sys_workflow_config,b.before_row);
        UPDATE sys_workflow_config SET config_json=old.config_json,status=old.status,
            config_fingerprint=old.config_fingerprint,version=old.version,
            update_by=old.update_by,update_time=old.update_time WHERE config_id=b.config_id;
        EXECUTE format('COMMENT ON COLUMN sf_rca_report.stage IS %L',b.stage_comment);
        UPDATE public.rca_measure_plan_config_backup_20261111 SET applied=false WHERE config_id=b.config_id;
    END LOOP;
END $$;
COMMIT;
