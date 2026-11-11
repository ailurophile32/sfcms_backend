-- PostgreSQL：仅交付，执行前核定环境、实例、目标库和 public 下实际结构。
-- 只调整 RCA 配置及系统列标题；旧实例、历史快照、任务、日志、正文和个人列偏好不变。
-- 同事务保存回滚所需原值；备份表须保留至验收及回滚窗口结束，不要提前删除。
BEGIN;
SET LOCAL lock_timeout = '5s';
SET LOCAL statement_timeout = '30s';
SET LOCAL search_path = pg_catalog, public;
LOCK TABLE sys_workflow_config, sys_workflow_config_snapshot, sys_table_column_default
    IN SHARE ROW EXCLUSIVE MODE;

CREATE TABLE IF NOT EXISTS public.rca_node_fields_20261111_backup (
    kind varchar(16) NOT NULL,
    row_id bigint NOT NULL,
    before_row jsonb,
    after_row jsonb NOT NULL,
    applied boolean NOT NULL DEFAULT true,
    PRIMARY KEY (kind, row_id)
);

-- 只按稳定 key 改固定文案，不覆盖管理员自定义按钮文案或办理人规则。
CREATE OR REPLACE FUNCTION pg_temp.rca_node_display(document jsonb)
RETURNS jsonb LANGUAGE sql IMMUTABLE STRICT AS $$
    SELECT jsonb_set(jsonb_set(document, '{nodes}', (
        SELECT jsonb_agg(CASE
            WHEN item->>'nodeCode' = 'DUTY_MEASURE'
                THEN jsonb_set(item, '{name}', '"纠正措施"'::jsonb)
            WHEN item->>'nodeCode' = 'ANALYSIS'
                 AND item->>'submitButtonText' = '提交至责任判定与纠正措施'
                THEN jsonb_set(item, '{submitButtonText}', '"提交至纠正措施"'::jsonb)
            ELSE item END ORDER BY ord)
        FROM jsonb_array_elements(document->'nodes') WITH ORDINALITY n(item, ord)
    )), '{sections}', coalesce((
        SELECT jsonb_agg(CASE WHEN item->>'key' = 'duty_measure'
            THEN jsonb_set(item, '{name}', '"纠正措施"'::jsonb) ELSE item END ORDER BY ord)
        FROM jsonb_array_elements(document->'sections') WITH ORDINALITY s(item, ord)
    ), '[]'::jsonb));
$$;

DO $$
DECLARE
    c record;
    d record;
    published sys_workflow_config_snapshot%ROWTYPE;
    changed jsonb;
    frozen jsonb;
    saved jsonb;
    new_snapshot_id bigint;
    next_version text;
    next_fingerprint text;
    suffix integer;
BEGIN
    IF (SELECT count(*) FROM sys_workflow_config WHERE form_key = 3 AND del_flag = '0' AND status::text = '0') > 1 THEN
        RAISE EXCEPTION '存在多个启用 RCA 配置，请先核定唯一启用版本';
    END IF;
    IF EXISTS (SELECT 1 FROM public.rca_node_fields_20261111_backup WHERE NOT applied) THEN
        RAISE EXCEPTION '本迁移已回滚，禁止重用原备份再次升级；请另行评审新迁移';
    END IF;
    -- 先处理停用配置，启用配置最后追加，确保全局最新 RCA 发布快照属于启用配置。
    FOR c IN SELECT * FROM sys_workflow_config WHERE form_key = 3 AND del_flag = '0'
             ORDER BY (status::text = '0'), config_id FOR UPDATE LOOP
        IF jsonb_typeof(c.config_json::jsonb->'nodes') IS DISTINCT FROM 'array'
           OR (SELECT count(*) FROM jsonb_array_elements(c.config_json::jsonb->'nodes') n
               WHERE n->>'nodeCode' = 'DUTY_MEASURE') <> 1 THEN
            RAISE EXCEPTION 'RCA 配置 % 缺少唯一 DUTY_MEASURE 节点', c.config_id;
        END IF;
        changed := pg_temp.rca_node_display(c.config_json::jsonb);
        SELECT * INTO published FROM sys_workflow_config_snapshot
        WHERE config_id = c.config_id AND del_flag = '0' ORDER BY snapshot_id DESC LIMIT 1;
        frozen := CASE WHEN published.snapshot_id IS NULL THEN changed
                       ELSE pg_temp.rca_node_display(published.config_snapshot::jsonb) END;
        IF changed = c.config_json::jsonb
           AND (c.status::text <> '0' OR published.snapshot_id IS NULL
                OR frozen = published.config_snapshot::jsonb) THEN CONTINUE; END IF;
        IF EXISTS (SELECT 1 FROM public.rca_node_fields_20261111_backup
                   WHERE kind = 'config' AND row_id = c.config_id) THEN
            RAISE EXCEPTION 'RCA 配置 % 在迁移后再次变化，禁止覆盖原备份', c.config_id;
        END IF;
        IF published.snapshot_id IS NOT NULL AND
           (SELECT count(*) FROM jsonb_array_elements(frozen->'nodes') n
            WHERE n->>'nodeCode' = 'DUTY_MEASURE' AND n->>'name' = '纠正措施') <> 1 THEN
            RAISE EXCEPTION 'RCA 配置 % 的发布快照节点异常', c.config_id;
        END IF;
        next_version := c.version;
        next_fingerprint := c.config_fingerprint;
        IF c.status::text = '0' AND published.snapshot_id IS NOT NULL THEN
            suffix := 1;
            LOOP
                next_version := 'rca-fields-20261111-' || suffix;
                EXIT WHEN next_version IS DISTINCT FROM c.version AND NOT EXISTS (
                    SELECT 1 FROM sys_workflow_config_snapshot
                    WHERE config_id = c.config_id AND version = next_version);
                suffix := suffix + 1;
            END LOOP;
            next_fingerprint := next_version || ':node-display';
        END IF;
        UPDATE sys_workflow_config
        SET config_json = changed::text, version = next_version,
            config_fingerprint = next_fingerprint, update_by = 'rca-fields-migration', update_time = localtimestamp
        WHERE config_id = c.config_id;
        SELECT to_jsonb(t) INTO saved FROM sys_workflow_config t WHERE config_id = c.config_id;
        INSERT INTO public.rca_node_fields_20261111_backup VALUES ('config', c.config_id, to_jsonb(c), saved, true);
        IF c.status::text = '0' AND published.snapshot_id IS NOT NULL THEN
            INSERT INTO sys_workflow_config_snapshot (
                config_id, flow_code, flow_name, form_type, form_key, version,
                manager_user_id, manager_user_name, config_fingerprint, config_snapshot,
                del_flag, create_by, create_time, remark
            ) VALUES (
                c.config_id, published.flow_code, published.flow_name, published.form_type, 3, next_version,
                published.manager_user_id, published.manager_user_name, next_fingerprint, frozen::text,
                '0', 'rca-fields-migration', localtimestamp, '纠正措施节点改名，继承已发布冻结办理人，仅新实例生效'
            ) RETURNING snapshot_id INTO new_snapshot_id;
            SELECT to_jsonb(t) INTO saved FROM sys_workflow_config_snapshot t WHERE snapshot_id = new_snapshot_id;
            INSERT INTO public.rca_node_fields_20261111_backup VALUES ('snapshot', new_snapshot_id, NULL, saved, true);
        END IF;
    END LOOP;
    FOR d IN SELECT * FROM sys_table_column_default
             WHERE table_name = 'overlay-rca-duty-measures'
               AND column_key = 'responsibleDeptName' AND display_name = '责任部门' FOR UPDATE LOOP
        IF EXISTS (SELECT 1 FROM public.rca_node_fields_20261111_backup WHERE kind = 'column' AND row_id = d.id) THEN
            RAISE EXCEPTION '系统列 % 在迁移后再次变化，禁止覆盖原备份', d.id;
        END IF;
        UPDATE sys_table_column_default SET display_name = '纠正部门' WHERE id = d.id;
        SELECT to_jsonb(t) INTO saved FROM sys_table_column_default t WHERE id = d.id;
        INSERT INTO public.rca_node_fields_20261111_backup VALUES ('column', d.id, to_jsonb(d), saved, true);
    END LOOP;
    -- 不删除判定列的历史偏好；双端注册白名单使其失效，回滚代码时仍可恢复原展示。
END $$;
SELECT current_database() AS target_database, kind, count(*) AS changed_rows
FROM public.rca_node_fields_20261111_backup WHERE applied GROUP BY kind ORDER BY kind;
COMMIT;
