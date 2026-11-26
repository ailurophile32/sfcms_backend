-- 回滚上述流程定义迁移；旧业务数据和发布快照均不处理。
-- 仅允许回滚迁移后尚未保存/发布/修改的配置，先检查所有记录再整体恢复。
-- 已保存或发布后如需回滚，须人工审查备份，禁止覆盖后续配置变更。
BEGIN;
SET LOCAL lock_timeout='5s';
LOCK TABLE public.sys_workflow_config IN SHARE ROW EXCLUSIVE MODE;
DO $rollback$
DECLARE b record; c record;
BEGIN
    IF to_regclass('public.sf_witness_flow_merge_backup_20261126') IS NULL THEN
        RAISE EXCEPTION '缺少流程合并备份表，不能回滚';
    END IF;
    FOR b IN SELECT * FROM public.sf_witness_flow_merge_backup_20261126
             WHERE rolled_back_at IS NULL ORDER BY config_id FOR UPDATE LOOP
        SELECT * INTO c FROM public.sys_workflow_config WHERE config_id=b.config_id FOR UPDATE;
        IF NOT FOUND OR c.config_json::jsonb IS DISTINCT FROM b.after_config_json
           OR c.config_fingerprint IS DISTINCT FROM b.after_fingerprint
           OR c.update_by IS DISTINCT FROM 'sql:witness-merge-20261126'
           OR c.update_time IS DISTINCT FROM b.after_update_time
           OR (to_jsonb(c)-ARRAY['config_json','config_fingerprint','update_by','update_time'])
              IS DISTINCT FROM (b.before_row-ARRAY['config_json','config_fingerprint','update_by','update_time']) THEN
            RAISE EXCEPTION '流程配置ID=%在迁移后已被保存/发布/修改或删除，拒绝覆盖，请人工审查备份',b.config_id;
        END IF;
    END LOOP;
    FOR b IN SELECT * FROM public.sf_witness_flow_merge_backup_20261126
             WHERE rolled_back_at IS NULL ORDER BY config_id LOOP
        UPDATE public.sys_workflow_config SET
            config_json=b.before_row->>'config_json',
            config_fingerprint=b.before_row->>'config_fingerprint',
            update_by=b.before_row->>'update_by',
            update_time=(b.before_row->>'update_time')::timestamp
        WHERE config_id=b.config_id;
        UPDATE public.sf_witness_flow_merge_backup_20261126
            SET rolled_back_at=current_timestamp WHERE config_id=b.config_id;
    END LOOP;
END;
$rollback$;
COMMIT;
