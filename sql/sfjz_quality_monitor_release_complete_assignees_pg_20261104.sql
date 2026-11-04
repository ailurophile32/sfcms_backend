-- 补齐十节点流程的明确办理人；不改表、不迁移旧实例，也不复制其它库的用户或业务数据。
-- 在 sfjzcms、sfjzcms_clean 执行前备份 form_key=2 的配置行。
-- 保留有效已选人员；缺失人员从本库对应启用角色解析为稳定 user_id。
-- 仅有 admin 的干净库使用 admin 作为初始办理人和流程管理员，不创建演示账号。
-- 配置补齐后必须通过现有服务保存校验、发布新快照并启用；不得直接 INSERT 发布快照。
-- 回滚：新流程未被使用前恢复本次备份的配置；已经启动的新实例不改写冻结快照。
BEGIN;
SET LOCAL lock_timeout = '5s';
SET LOCAL statement_timeout = '30s';
DO $$
DECLARE
    config record;
    node jsonb;
    nodes jsonb;
    result_nodes jsonb;
    strategy text;
    operator_config jsonb;
    selected_ids jsonb;
    selected_names jsonb;
    requested_role_key text;
    selected_role bigint;
    administrator bigint;
    manager_id bigint;
    manager_name text;
    active_count integer;
    new_config jsonb;
    new_version text;
    suffix integer;
BEGIN
    IF current_database() NOT IN ('sfjzcms', 'sfjzcms_clean') THEN
        RAISE EXCEPTION 'Unexpected database for assignee completion: %', current_database();
    END IF;
    SELECT count(*), min(user_id) FILTER (WHERE user_name = 'admin') INTO active_count, administrator
        FROM sys_user WHERE del_flag = '0' AND status = '0' AND active_flag = 'Y';
    FOR config IN SELECT * FROM sys_workflow_config WHERE form_key = 2 AND del_flag = '0' FOR UPDATE LOOP
        nodes := config.config_json::jsonb -> 'nodes';
        IF jsonb_array_length(nodes) IS DISTINCT FROM 10 THEN
            RAISE EXCEPTION 'Configuration % must already use the ten-node contract', config.config_id;
        END IF;
        result_nodes := '[]'::jsonb;
        FOR node IN SELECT value FROM jsonb_array_elements(nodes) LOOP
            IF (node ->> 'type')::integer <> 3 THEN
                strategy := node ->> 'operatorStrategy';
                operator_config := node -> 'operatorConfigs' -> strategy;
                selected_ids := coalesce(operator_config -> 'operatorUserIds', '[]'::jsonb);
                IF strategy IN ('1', '2', '3', '4') AND jsonb_array_length(selected_ids) = 0
                    AND NOT EXISTS (SELECT 1 FROM jsonb_array_elements(coalesce(operator_config -> 'operatorRules', '[]'::jsonb)) rule
                        WHERE jsonb_array_length(coalesce(rule -> 'staffIds', '[]'::jsonb)) > 0) THEN
                    requested_role_key := CASE node ->> 'nodeCode'
                        WHEN 'LOGISTICS_START' THEN 'workflow_logistics_dept'
                        WHEN 'EXTERNAL_INSPECTION' THEN 'workflow_external_inspection'
                        WHEN 'MONITOR_RETURN' THEN 'workflow_external_inspection'
                        WHEN 'APPROVAL_RELEASE' THEN 'workflow_project_manager'
                        WHEN 'MONITOR_APPROVAL_RELEASE' THEN 'workflow_project_manager'
                        ELSE 'workflow_supervision_specialist' END;
                    SELECT r.role_id INTO selected_role FROM sys_role r
                        WHERE r.role_key = requested_role_key AND r.status = '0' AND r.del_flag = '0' LIMIT 1;
                    SELECT coalesce(jsonb_agg(u.user_id ORDER BY u.user_id), '[]'::jsonb),
                        coalesce(jsonb_agg(coalesce(nullif(u.nick_name, ''), u.user_name) ORDER BY u.user_id), '[]'::jsonb)
                        INTO selected_ids, selected_names
                        FROM sys_user u WHERE u.del_flag = '0' AND u.status = '0' AND u.active_flag = 'Y'
                          AND EXISTS (SELECT 1 FROM sys_user_role ur WHERE ur.user_id = u.user_id AND ur.role_id = selected_role);
                    IF jsonb_array_length(selected_ids) = 0 AND active_count = 1 AND administrator IS NOT NULL THEN
                        selected_ids := jsonb_build_array(administrator);
                        SELECT jsonb_build_array(coalesce(nullif(nick_name, ''), user_name)) INTO selected_names
                            FROM sys_user WHERE user_id = administrator;
                    END IF;
                    IF jsonb_array_length(selected_ids) = 0 THEN
                        RAISE EXCEPTION 'No active assignee for node % in database %', node ->> 'nodeCode', current_database();
                    END IF;
                    node := node || jsonb_build_object('operatorStrategy', 1, 'operatorConfigs',
                        jsonb_build_object('1', jsonb_strip_nulls(jsonb_build_object(
                            'role', coalesce(node ->> 'role', ''), 'roleId', selected_role,
                            'operatorRules', '[]'::jsonb, 'operatorUserIds', selected_ids, 'operatorUsers', selected_names))));
                END IF;
                -- 未配置实际收件人的抄送不生成消息、不虚构接收人，也不阻止流程发布。
                IF jsonb_array_length(coalesce(node -> 'ccTargetIds', '[]'::jsonb)) = 0 THEN
                    node := node || jsonb_build_object('actions', (node -> 'actions') - 'cc',
                        'ccEnabled', false, 'ccTiming', '', 'ccTargetIds', '[]'::jsonb, 'ccTargets', '[]'::jsonb);
                END IF;
            END IF;
            result_nodes := result_nodes || jsonb_build_array(node);
        END LOOP;
        manager_id := config.manager_user_id;
        IF NOT EXISTS (SELECT 1 FROM sys_user WHERE user_id = manager_id AND del_flag = '0' AND status = '0' AND active_flag = 'Y') THEN
            manager_id := administrator;
        END IF;
        IF manager_id IS NULL THEN RAISE EXCEPTION 'No valid workflow manager'; END IF;
        SELECT coalesce(nullif(nick_name, ''), user_name) INTO manager_name FROM sys_user WHERE user_id = manager_id;
        new_config := jsonb_set(config.config_json::jsonb, '{nodes}', result_nodes);
        IF new_config IS DISTINCT FROM config.config_json::jsonb OR manager_id IS DISTINCT FROM config.manager_user_id THEN
            suffix := 1;
            LOOP
                new_version := left(config.version, 38) || '-ready' || suffix;
                EXIT WHEN NOT EXISTS (SELECT 1 FROM sys_workflow_config_snapshot
                    WHERE config_id = config.config_id AND trim(version) = new_version);
                suffix := suffix + 1;
            END LOOP;
            UPDATE sys_workflow_config SET config_json = new_config::text, version = new_version,
                config_fingerprint = NULL, manager_user_id = manager_id, manager_user_name = manager_name,
                update_by = 'admin', update_time = CURRENT_TIMESTAMP
                WHERE config_id = config.config_id;
        END IF;
    END LOOP;
END;
$$;
COMMIT;
