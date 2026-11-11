-- 只读核验：升级后应为七节点、审批type=1、执行回退至方案且顺序重审。
DO $$ BEGIN
    IF current_setting('sfjzcms.target_database',true) IS DISTINCT FROM current_database() THEN
        RAISE EXCEPTION '目标库未核定';
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM sys_workflow_config WHERE form_key=3 AND del_flag='0') THEN
        RAISE EXCEPTION '未找到意见整改单配置';
    END IF;
    IF EXISTS (SELECT 1 FROM sys_workflow_config c WHERE c.form_key=3 AND c.del_flag='0' AND (
        (SELECT jsonb_agg(n->>'nodeCode' ORDER BY ord)
           FROM jsonb_array_elements(c.config_json::jsonb->'nodes') WITH ORDINALITY AS x(n,ord))
        IS DISTINCT FROM '["PROBLEM","ANALYSIS","MEASURE_PLAN","MEASURE_PLAN_APPROVAL","DUTY_MEASURE","CLOSE_VERIFY","COMPLETED"]'::jsonb
        OR c.config_json::jsonb#>>'{nodes,3,type}' IS DISTINCT FROM '1'
        OR c.config_json::jsonb#>'{nodes,4,rollbackRule}' IS DISTINCT FROM
            '{"range":"specified","targetNodeCode":"MEASURE_PLAN","resubmitMode":"normal"}'::jsonb)) THEN
        RAISE EXCEPTION '七节点结构、审批类型或执行回退规则不正确';
    END IF;
END $$;
SELECT current_database() AS target_database,c.config_id,c.status,c.version,
    (SELECT jsonb_agg(n->>'nodeCode' ORDER BY ord)
       FROM jsonb_array_elements(c.config_json::jsonb->'nodes') WITH ORDINALITY AS x(n,ord)) AS node_codes,
    c.config_json::jsonb#>'{nodes,3}' AS approval_node,
    c.config_json::jsonb#>'{nodes,4,rollbackRule}' AS execution_return_rule,
    c.config_json::jsonb#>'{nodes,2,operatorConfigs}' AS plan_operators
FROM sys_workflow_config c WHERE c.form_key=3 AND c.del_flag='0' ORDER BY c.config_id;
SELECT config_id,applied,before_row->>'version' AS original_version,
    after_row->>'version' AS unchanged_version
FROM public.rca_measure_plan_config_backup_20261111 ORDER BY config_id;
