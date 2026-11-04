-- PostgreSQL：直接执行，无需预检或备份参数；可重复执行。
-- 更新有效 RCA 配置，已发布的启用配置继承原冻结办理人并追加新版快照。
-- 未发布配置仍由既有流程发起逻辑自动冻结；不改旧实例、业务数据和历史快照。
BEGIN;
SET LOCAL lock_timeout = '5s';
LOCK TABLE sys_workflow_config, sys_workflow_config_snapshot IN SHARE ROW EXCLUSIVE MODE;
DO $$
DECLARE
    c record;
    published sys_workflow_config_snapshot%ROWTYPE;
    documents jsonb[];
    i integer;
    suffix integer;
    next_version text;
    next_fingerprint text;
BEGIN
    FOR c IN SELECT * FROM sys_workflow_config WHERE form_key = 3 AND del_flag = '0' ORDER BY config_id FOR UPDATE LOOP
        SELECT * INTO published FROM sys_workflow_config_snapshot
        WHERE config_id = c.config_id AND del_flag = '0' ORDER BY snapshot_id DESC LIMIT 1;
        documents := ARRAY[c.config_json::jsonb, coalesce(published.config_snapshot::jsonb, c.config_json::jsonb)];
        -- 配置正文和冻结快照分别删除节点，保留各自的办理人、会签、通知等设置。
        FOR i IN 1..2 LOOP
            documents[i] := jsonb_set(jsonb_set(documents[i], '{sections}', coalesce((
                SELECT jsonb_agg(s.item ORDER BY s.ord)
                FROM jsonb_array_elements(documents[i]->'sections') WITH ORDINALITY s(item, ord)
                WHERE s.item->>'key' <> 'cause_review'
            ), '[]'::jsonb)), '{nodes}', coalesce((
                SELECT jsonb_agg(CASE WHEN n.node#>>'{rollbackRule,targetNodeCode}' = 'CAUSE_REVIEW'
                                     THEN jsonb_set(n.node, '{rollbackRule,targetNodeCode}', '"ANALYSIS"'::jsonb)
                                     ELSE n.node END ORDER BY n.ord)
                FROM (
                    SELECT CASE WHEN v.item->>'nodeCode' = 'ANALYSIS'
                                THEN v.item || jsonb_build_object('submitButtonText', '提交至责任判定与纠正措施')
                                ELSE v.item END AS node, v.ord
                    FROM jsonb_array_elements(documents[i]->'nodes') WITH ORDINALITY v(item, ord)
                    WHERE v.item->>'nodeCode' <> 'CAUSE_REVIEW'
                ) n
            ), '[]'::jsonb));
        END LOOP;
        -- 已升级且当前启用配置已对应最新快照时，重跑不重复升版或生成历史记录。
        IF documents[1] = c.config_json::jsonb AND (c.status::text <> '0' OR published.snapshot_id IS NULL OR (
            documents[2] = published.config_snapshot::jsonb AND published.version = c.version
            AND published.config_fingerprint IS NOT DISTINCT FROM c.config_fingerprint
            AND published.snapshot_id = (SELECT max(snapshot_id) FROM sys_workflow_config_snapshot WHERE form_key = 3 AND del_flag = '0')
        )) THEN CONTINUE; END IF;
        FOR i IN 1..2 LOOP
            IF (SELECT jsonb_agg(n.item->>'nodeCode' ORDER BY n.ord)
                FROM jsonb_array_elements(documents[i]->'nodes') WITH ORDINALITY n(item, ord))
                IS DISTINCT FROM '["PROBLEM","ANALYSIS","DUTY_MEASURE","CLOSE_VERIFY","COMPLETED"]'::jsonb THEN
                RAISE EXCEPTION 'RCA 配置 % 节点结构异常，无法删除原因审核节点', c.config_id;
            END IF;
        END LOOP;
        suffix := 1;
        LOOP
            next_version := 'rca4-20261102-' || suffix;
            EXIT WHEN next_version <> c.version AND NOT EXISTS (
                SELECT 1 FROM sys_workflow_config_snapshot WHERE config_id = c.config_id AND trim(version) = next_version
            );
            suffix := suffix + 1;
        END LOOP;
        -- 配置与新版快照使用同一升级标识，防止发起时误用旧快照或再次发布同一版本。
        next_fingerprint := next_version || ':rca-four-node';
        UPDATE sys_workflow_config SET config_json = documents[1]::text, version = next_version,
            config_fingerprint = next_fingerprint, update_by = 'admin', update_time = localtimestamp
        WHERE config_id = c.config_id;
        IF c.status::text = '0' AND published.snapshot_id IS NOT NULL THEN
            INSERT INTO sys_workflow_config_snapshot (
                config_id, flow_code, flow_name, form_type, form_key, version,
                manager_user_id, manager_user_name, config_fingerprint, config_snapshot,
                del_flag, create_by, create_time, remark
            ) VALUES (
                c.config_id, published.flow_code, published.flow_name, published.form_type, 3, next_version,
                published.manager_user_id, published.manager_user_name, next_fingerprint, documents[2]::text,
                '0', 'admin', localtimestamp, 'RCA 删除原因审核节点，继承原发布配置的冻结办理人'
            );
        END IF;
    END LOOP;
END $$;
COMMENT ON COLUMN sf_rca_report.stage IS '阶段：0问题登记 1组织原因分析 2责任判定与纠正措施 3关闭验证 4完成';
COMMIT;
SELECT config_id, flow_code, version, status FROM sys_workflow_config WHERE form_key = 3 AND del_flag = '0' ORDER BY config_id;
