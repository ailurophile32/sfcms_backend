-- PostgreSQL：质量监装放行拆为十节点，仅升级配置，不迁移、清理或兼容旧业务实例。
-- 分别连接 sfjzcms、sfjzcms_clean、sfjzcms_test 执行。执行前备份 form_key=2 的配置行。
-- 新代码部署后通过现有 publishWorkflowConfig 发布新版本，生成办理人冻结快照。
-- 保留原启停状态及流程管理员；未指定上传人的配置保留空办理人，必须补齐后再发布。
-- 回滚：在新流程尚未产生业务数据时恢复备份配置及旧代码；不改写历史快照、任务和日志。
BEGIN;
SET LOCAL lock_timeout = '5s';
SET LOCAL statement_timeout = '30s';
SET LOCAL search_path = pg_catalog, public;

DO $$
BEGIN
    IF current_database() NOT IN ('sfjzcms', 'sfjzcms_clean', 'sfjzcms_test') THEN
        RAISE EXCEPTION 'Unexpected database: %', current_database();
    END IF;
END;
$$;

LOCK TABLE sys_workflow_config IN SHARE ROW EXCLUSIVE MODE;

-- 配置一次性写入当前数值策略契约，运行时不接受历史文字策略。
CREATE OR REPLACE FUNCTION pg_temp.qmr_operator_node(node jsonb)
RETURNS jsonb LANGUAGE plpgsql AS $$
DECLARE
    strategy integer;
    previous_key text := node ->> 'operatorStrategy';
    selected jsonb;
BEGIN
    IF node ->> 'nodeCode' IN ('APPROVAL_RELEASE', 'MONITOR_APPROVAL_RELEASE')
        AND coalesce((node ->> 'ccEnabled')::boolean, false) = false THEN
        node := jsonb_set(node, '{actions}', (node -> 'actions') - 'cc');
    END IF;
    IF (node ->> 'type')::integer = 3 THEN
        RETURN node - 'operatorStrategy' - 'operatorConfigs';
    END IF;
    strategy := CASE previous_key
        WHEN 'all' THEN 0 WHEN 'role' THEN 1 WHEN 'workArea' THEN 2 WHEN 'department' THEN 3
        WHEN 'externalCompany' THEN 4 WHEN 'initiator' THEN 5 WHEN 'initiatorDepartmentAssignee' THEN 6
        WHEN 'previousNodeSpecified' THEN 7
        ELSE CASE WHEN previous_key ~ '^[0-7]$' THEN previous_key::integer ELSE NULL END END;
    IF strategy IS NULL THEN RAISE EXCEPTION 'Unsupported operator strategy: %', previous_key; END IF;
    selected := coalesce(node -> 'operatorConfigs' -> strategy::text, node -> 'operatorConfigs' -> previous_key,
        jsonb_build_object('role', coalesce(node ->> 'role', ''), 'roleId', node -> 'roleId',
            'operatorRules', coalesce(node -> 'operatorRules', '[]'::jsonb),
            'operatorUsers', coalesce(node -> 'operatorUsers', '[]'::jsonb),
            'operatorUserIds', coalesce(node -> 'operatorUserIds', '[]'::jsonb)));
    RETURN node || jsonb_build_object('operatorStrategy', strategy, 'operatorConfigs',
        CASE WHEN strategy IN (0, 5, 7) THEN '{}'::jsonb ELSE jsonb_build_object(strategy::text, selected) END);
END;
$$;

-- 只做一次配置转换；十节点配置重复执行时保持版本、指纹和办理人不变。
CREATE OR REPLACE FUNCTION pg_temp.qmr_split_nodes(source jsonb)
RETURNS jsonb LANGUAGE plpgsql AS $$
DECLARE
    nodes jsonb := source -> 'nodes';
    result_nodes jsonb := '[]'::jsonb;
    item jsonb;
    manager_node jsonb;
    confirmer_node jsonb;
    uploader jsonb;
    is_monitor boolean;
    count_split integer := 0;
BEGIN
    IF jsonb_array_length(nodes) = 10 THEN
        IF nodes #>> '{3,nodeCode}' <> 'APPROVAL_RELEASE'
            OR nodes #>> '{4,nodeCode}' <> 'APPROVAL_CONFIRM'
            OR nodes #>> '{7,nodeCode}' <> 'MONITOR_APPROVAL_RELEASE'
            OR nodes #>> '{8,nodeCode}' <> 'MONITOR_APPROVAL_CONFIRM' THEN
            RAISE EXCEPTION 'Unexpected ten-node quality release configuration';
        END IF;
        result_nodes := nodes;
    ELSIF jsonb_array_length(nodes) IS DISTINCT FROM 8 THEN
        RAISE EXCEPTION 'Expected eight-node quality release configuration before upgrade';
    ELSE
    FOR item IN SELECT value FROM jsonb_array_elements(nodes) LOOP
        IF item ->> 'nodeCode' IN ('APPROVAL_CLOSE', 'MONITOR_APPROVAL_CLOSE') THEN
            is_monitor := item ->> 'nodeCode' = 'MONITOR_APPROVAL_CLOSE';
            uploader := CASE WHEN item ->> 'attachmentUploaderUserId' ~ '^[1-9][0-9]*$'
                THEN jsonb_build_array((item ->> 'attachmentUploaderUserId')::bigint) ELSE '[]'::jsonb END;
            manager_node := jsonb_build_object(
                'nodeCode', CASE WHEN is_monitor THEN 'MONITOR_APPROVAL_RELEASE' ELSE 'APPROVAL_RELEASE' END,
                'name', CASE WHEN is_monitor THEN '监装审批放行' ELSE '审批放行' END,
                'type', 0, 'role', '项目经理', 'operatorStrategy', 1,
                'operatorConfigs', jsonb_build_object('1', jsonb_build_object(
                    'role', '', 'operatorRules', '[]'::jsonb, 'operatorUsers', '[]'::jsonb, 'operatorUserIds', uploader)),
                'sectionKeys', jsonb_build_array(CASE WHEN is_monitor THEN 'monitor_confirmation' ELSE 'approval_parallel' END),
                'actions', jsonb_build_array('submit', 'withdraw', 'reject', 'transfer', 'communicate', 'upload'),
                'allowReject', true, 'optional', false, 'signMode', 0,
                'deadlineDays', coalesce(item -> 'deadlineDays', '3'::jsonb), 'submitButtonText', '',
                'ccEnabled', false, 'ccTiming', '', 'ccTargets', '[]'::jsonb, 'ccTargetIds', '[]'::jsonb);
            confirmer_node := (item - 'attachmentUploaderUserId' - 'attachmentUploader' - 'assignees')
                || jsonb_build_object(
                    'nodeCode', CASE WHEN is_monitor THEN 'MONITOR_APPROVAL_CONFIRM' ELSE 'APPROVAL_CONFIRM' END,
                    'name', CASE WHEN is_monitor THEN '监装审批确认' ELSE '审批确认' END,
                    'type', 1, 'role', '监造专员', 'optional', false, 'submitButtonText', '',
                    'sectionKeys', jsonb_build_array(CASE WHEN is_monitor THEN 'monitor_release_approval' ELSE 'monitor_approval' END));
            result_nodes := result_nodes || jsonb_build_array(manager_node, confirmer_node);
            count_split := count_split + 1;
        ELSE
            result_nodes := result_nodes || jsonb_build_array(item);
        END IF;
    END LOOP;
    IF count_split <> 2 OR jsonb_array_length(result_nodes) <> 10 THEN
        RAISE EXCEPTION 'Both merged approval nodes must exist';
    END IF;
    END IF;
    SELECT jsonb_agg(pg_temp.qmr_operator_node(value) ORDER BY ordinality) INTO result_nodes
        FROM jsonb_array_elements(result_nodes) WITH ORDINALITY;
    source := jsonb_set(source, '{nodes}', result_nodes);
    RETURN jsonb_set(source, '{sections}', (
        SELECT jsonb_agg(CASE section ->> 'key'
            WHEN 'approval_parallel' THEN section || '{"name":"审批放行","required":false}'::jsonb
            WHEN 'monitor_approval' THEN section || '{"name":"审批确认","required":true}'::jsonb
            WHEN 'monitor_confirmation' THEN section || '{"name":"监装审批放行","required":false}'::jsonb
            WHEN 'monitor_release_approval' THEN section || '{"name":"监装审批确认","required":true}'::jsonb
            ELSE section END ORDER BY ordinality)
        FROM jsonb_array_elements(source -> 'sections') WITH ORDINALITY AS s(section, ordinality)
    ));
END;
$$;

UPDATE sys_workflow_config
SET config_json = pg_temp.qmr_split_nodes(config_json::jsonb)::text,
    version = CASE WHEN jsonb_array_length(config_json::jsonb -> 'nodes') = 8
        THEN left(version, 40) || '-split10' ELSE version END,
    config_fingerprint = NULL,
    update_by = 'admin', update_time = CURRENT_TIMESTAMP
WHERE form_key = 2 AND del_flag = '0'
  AND config_json::jsonb IS DISTINCT FROM pg_temp.qmr_split_nodes(config_json::jsonb);

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM sys_workflow_config
        WHERE form_key = 2 AND del_flag = '0'
          AND jsonb_array_length(config_json::jsonb -> 'nodes') <> 10) THEN
        RAISE EXCEPTION 'Quality release configuration upgrade incomplete';
    END IF;
END;
$$;
COMMIT;

-- 以下仅更新字段说明，需由表所有者或具备对应 DDL 权限的账号执行。
COMMENT ON COLUMN public.sf_quality_monitor_release.stage IS
    '业务阶段：1物流发起 2放行准备 3质量放行 4审批放行 5审批确认 6监装准备 7监装执行 8监装审批放行 9监装审批确认 10完成';
