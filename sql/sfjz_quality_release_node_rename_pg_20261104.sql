-- PostgreSQL：质量监装放行的“外检执行”节点统一更名为“质量放行”。
-- 分别连接 sfjzcms、sfjzcms_clean、sfjzcms_test 执行；禁止跨库复制业务数据。
-- 执行前备份下列六表 form_key=2 的相关名称/JSON 字段、主键及 stage 列注释。
-- 回滚使用该次备份生成的逐行恢复 SQL；不能全库把“质量放行”替换回旧名称。
-- 不改变节点编码、阶段数值、版本、指纹关联、办理人、状态、时间或用户填写内容。
BEGIN;
SET LOCAL lock_timeout = '5s';
SET LOCAL statement_timeout = '30s';
SET LOCAL search_path = pg_catalog, public;
DO $$
BEGIN
    IF current_database() NOT IN ('sfjzcms', 'sfjzcms_clean', 'sfjzcms_test') THEN
        RAISE EXCEPTION 'Unexpected database for quality-release node rename: %', current_database();
    END IF;
END;
$$;

-- 短事务内阻止并发写入，保证备份、名称修改和核验基于同一份数据；普通查询仍可读取。
LOCK TABLE sys_workflow_config, sys_workflow_config_snapshot, sys_workflow_instance,
           sys_workflow_task, sys_workflow_log, sys_workflow_message
    IN SHARE ROW EXCLUSIVE MODE;

-- 只改约定的名称字段，不对整个 JSON 做文本替换，避免误改意见、说明或附件信息。
CREATE OR REPLACE FUNCTION pg_temp.qmr_rename_node_labels(source jsonb)
RETURNS jsonb LANGUAGE plpgsql IMMUTABLE STRICT AS $$
DECLARE
    result jsonb := source;
    item record;
    field_name text;
BEGIN
    IF jsonb_typeof(source -> 'nodes') = 'array' THEN
        FOR item IN SELECT value, ordinality FROM jsonb_array_elements(source -> 'nodes') WITH ORDINALITY LOOP
            IF item.value ->> 'name' = '外检执行'
               AND (upper(item.value ->> 'nodeCode') = 'EXTERNAL_INSPECTION'
                    OR item.value -> 'sectionKeys' @> '["external_files"]'::jsonb) THEN
                result := jsonb_set(result, ARRAY['nodes', (item.ordinality - 1)::text, 'name'], '"质量放行"'::jsonb);
            END IF;
        END LOOP;
    END IF;
    IF jsonb_typeof(source -> 'sections') = 'array' THEN
        FOR item IN SELECT value, ordinality FROM jsonb_array_elements(source -> 'sections') WITH ORDINALITY LOOP
            IF item.value ->> 'key' = 'external_files' AND item.value ->> 'name' = '外检执行' THEN
                result := jsonb_set(result, ARRAY['sections', (item.ordinality - 1)::text, 'name'], '"质量放行"'::jsonb);
            END IF;
        END LOOP;
    END IF;
    -- 回退上下文只更新来源/目标节点的名称快照，不改变节点位置和重新提交方式。
    FOREACH field_name IN ARRAY ARRAY['fromNodeName', 'toNodeName'] LOOP
        IF source ->> field_name = '外检执行' THEN
            result := jsonb_set(result, ARRAY[field_name], '"质量放行"'::jsonb);
        END IF;
    END LOOP;
    RETURN result;
END;
$$;

-- 逻辑删除行也仅同步名称；del_flag 保持原值，恢复数据后不会再次出现旧名称。
DO $$
DECLARE
    target record;
    stage_comment text;
    remaining bigint;
BEGIN
    FOR target IN SELECT * FROM (VALUES
        ('sys_workflow_config', 'config_json'),
        ('sys_workflow_config_snapshot', 'config_snapshot'),
        ('sys_workflow_instance', 'config_snapshot'),
        ('sys_workflow_instance', 'rollback_context_json')
    ) AS fields(table_name, column_name) LOOP
        EXECUTE format(
            'UPDATE %I SET %I = pg_temp.qmr_rename_node_labels(%I::jsonb)::text '
            'WHERE form_key = 2 AND nullif(btrim(%I), '''') IS NOT NULL AND '
            'pg_temp.qmr_rename_node_labels(%I::jsonb) IS DISTINCT FROM %I::jsonb',
            target.table_name, target.column_name, target.column_name,
            target.column_name, target.column_name, target.column_name);
        EXECUTE format(
            'SELECT count(*) FROM %I WHERE form_key = 2 AND nullif(btrim(%I), '''') IS NOT NULL AND '
            'pg_temp.qmr_rename_node_labels(%I::jsonb) IS DISTINCT FROM %I::jsonb',
            target.table_name, target.column_name, target.column_name, target.column_name)
            INTO remaining;
        IF remaining <> 0 THEN
            RAISE EXCEPTION 'Node label migration incomplete: %.%', target.table_name, target.column_name;
        END IF;
    END LOOP;
    FOR target IN SELECT * FROM (VALUES
        ('sys_workflow_instance', 'current_node_name'),
        ('sys_workflow_task', 'node_name'),
        ('sys_workflow_task', 'to_node_name'),
        ('sys_workflow_log', 'node_name'),
        ('sys_workflow_log', 'to_node_name'),
        ('sys_workflow_message', 'node_name')
    ) AS fields(table_name, column_name) LOOP
        EXECUTE format('UPDATE %I SET %I = %L WHERE form_key = 2 AND %I = %L',
            target.table_name, target.column_name, '质量放行', target.column_name, '外检执行');
        EXECUTE format('SELECT count(*) FROM %I WHERE form_key = 2 AND %I = %L',
            target.table_name, target.column_name, '外检执行') INTO remaining;
        IF remaining <> 0 THEN
            RAISE EXCEPTION 'Node label migration incomplete: %.%', target.table_name, target.column_name;
        END IF;
    END LOOP;
    SELECT col_description('sf_quality_monitor_release'::regclass, attnum) INTO stage_comment
      FROM pg_attribute WHERE attrelid = 'sf_quality_monitor_release'::regclass AND attname = 'stage';
    IF position('外检执行' IN coalesce(stage_comment, '')) > 0 THEN
        EXECUTE format('COMMENT ON COLUMN sf_quality_monitor_release.stage IS %L',
            replace(stage_comment, '外检执行', '质量放行'));
    END IF;
END;
$$;

-- 名称迁移不重新发布，也不重建或推进实例；既有配置和发布快照的指纹关联保持一致。
COMMIT;
