-- 供方配置编码与厂内名称增量更新；不改业务表结构、编号模板、流水或历史快照/实例/日志。
-- 先执行供方业务拆分升级，再在已核实的 PostgreSQL 目标库维护窗口执行本文件。
-- 单个 DO 原子事务；默认 upgrade，回滚时仅将 v_mode 改为 rollback。
-- 回滚只恢复本脚本实际改动的字段；若这些字段随后被修改，整体拒绝回滚。
DO $migration$
DECLARE
    v_mode constant text := 'upgrade';
    v_target record;
    v_saved record;
    v_current jsonb;
    v_values jsonb;
    v_set text;
    v_supplier_config bigint;
    v_supplier_rule bigint;
BEGIN
    PERFORM pg_advisory_xact_lock(hashtext('supplier-config-names-20261116'));
    LOCK TABLE public.sys_menu, public.sys_workflow_config, public.sys_form_code IN SHARE ROW EXCLUSIVE MODE;
    CREATE TABLE IF NOT EXISTS public.sf_supplier_config_names_backup_20261116 (
        table_name text NOT NULL,
        record_id bigint NOT NULL,
        before_value jsonb NOT NULL,
        after_value jsonb NOT NULL,
        PRIMARY KEY (table_name, record_id)
    );
    COMMENT ON TABLE public.sf_supplier_config_names_backup_20261116 IS '配置编码及厂内名称更新的字段备份，仅用于本次回滚';

    IF v_mode = 'upgrade' THEN
        SELECT config_id INTO STRICT v_supplier_config FROM public.sys_workflow_config WHERE form_key = 8 AND del_flag = '0';
        SELECT rule_id INTO STRICT v_supplier_rule FROM public.sys_form_code WHERE form_type = 8 AND del_flag = '0';
        IF EXISTS (SELECT 1 FROM public.sys_workflow_config WHERE flow_code = 'WF_GFJZTZD'
            AND config_id <> v_supplier_config AND del_flag = '0') THEN
            RAISE EXCEPTION '流程编码 WF_GFJZTZD 已被其它业务占用';
        END IF;
        IF EXISTS (SELECT 1 FROM public.sys_form_code WHERE rule_code = 'GFJZTZ_CODE'
            AND rule_id <> v_supplier_rule AND del_flag = '0') THEN
            RAISE EXCEPTION '规则编码 GFJZTZ_CODE 已被其它业务占用';
        END IF;

        -- 仅记录要修改的字段，避免恢复名称时覆盖管理员设置、编号流水或其它配置。
        FOR v_target IN
            SELECT 'sys_menu' AS table_name, menu_id AS record_id,
                jsonb_build_object('menu_name', menu_name) AS before_value,
                jsonb_build_object('menu_name', CASE WHEN perms = 'planManagement:nuclearQualityPlan:list'
                    OR lower(trim(both '/' from replace(btrim(coalesce(component, '')), chr(92), '/')) COLLATE "C")
                        = 'planmanagement/nuclearqualityplan/index'
                    THEN '厂内核电质量计划' ELSE '厂内见证通知单' END) AS after_value
            FROM public.sys_menu WHERE del_flag = '0' AND menu_type = 'C' AND (
                perms IN ('planManagement:nuclearQualityPlan:list', 'planManagement:witnessNotice:list')
                OR lower(trim(both '/' from replace(btrim(coalesce(component, '')), chr(92), '/')) COLLATE "C")
                    IN ('planmanagement/nuclearqualityplan/index', 'planmanagement/witnessnotice/index'))
            UNION ALL
            SELECT 'sys_workflow_config', config_id,
                jsonb_build_object('flow_code', flow_code, 'flow_name', flow_name),
                jsonb_build_object('flow_code', CASE WHEN form_key = 8 THEN 'WF_GFJZTZD' ELSE flow_code END,
                    'flow_name', CASE form_key WHEN 0 THEN '厂内核电质量计划'
                        WHEN 4 THEN '厂内见证通知单' ELSE flow_name END)
            FROM public.sys_workflow_config WHERE form_key IN (0, 4, 8) AND del_flag = '0'
            UNION ALL
            SELECT 'sys_form_code', rule_id,
                jsonb_build_object('rule_code', rule_code, 'rule_name', rule_name),
                jsonb_build_object('rule_code', CASE WHEN form_type = 8 THEN 'GFJZTZ_CODE' ELSE rule_code END,
                    'rule_name', CASE form_type WHEN 0 THEN '厂内核电质量计划编号'
                        WHEN 4 THEN '厂内见证通知单编号' ELSE rule_name END)
            FROM public.sys_form_code WHERE form_type IN (0, 4, 8) AND del_flag = '0'
        LOOP
            INSERT INTO public.sf_supplier_config_names_backup_20261116
                SELECT v_target.table_name, v_target.record_id, v_target.before_value, v_target.after_value
                WHERE v_target.before_value IS DISTINCT FROM v_target.after_value
                ON CONFLICT (table_name, record_id) DO NOTHING;
        END LOOP;
    ELSIF v_mode <> 'rollback' THEN
        RAISE EXCEPTION '未知操作模式：%', v_mode;
    END IF;

    -- 表与主键白名单限定动态 SQL；字段备份只允许写入对应编码及名称列。
    FOR v_saved IN SELECT b.*, ids.id_column, ids.allowed_fields
        FROM public.sf_supplier_config_names_backup_20261116 b
        LEFT JOIN (VALUES ('sys_menu', 'menu_id', ARRAY['menu_name']),
            ('sys_workflow_config', 'config_id', ARRAY['flow_code', 'flow_name']),
            ('sys_form_code', 'rule_id', ARRAY['rule_code', 'rule_name'])) ids(table_name, id_column, allowed_fields)
            USING (table_name)
    LOOP
        IF v_saved.id_column IS NULL OR EXISTS (
            SELECT 1 FROM jsonb_object_keys(v_saved.before_value || v_saved.after_value) AS fields(name)
            WHERE NOT name = ANY(v_saved.allowed_fields)) THEN
            RAISE EXCEPTION '配置名称备份包含非目标表或字段，拒绝更新';
        END IF;
        EXECUTE format('SELECT to_jsonb(t) FROM public.%I t WHERE %I = $1 AND del_flag = ''0''',
            v_saved.table_name, v_saved.id_column) INTO v_current USING v_saved.record_id;
        IF v_current IS NULL OR NOT (v_current @> v_saved.after_value
            OR (v_mode = 'upgrade' AND v_current @> v_saved.before_value)) THEN
            RAISE EXCEPTION '配置 %.% 已被修改或删除，拒绝覆盖；请核对备份', v_saved.table_name, v_saved.record_id;
        END IF;
        v_values := CASE WHEN v_mode = 'upgrade' THEN v_saved.after_value ELSE v_saved.before_value END;
        IF NOT v_current @> v_values THEN
            SELECT string_agg(format('%I = %L', key, value), ', ') INTO v_set FROM jsonb_each_text(v_values);
            EXECUTE format('UPDATE public.%I SET %s WHERE %I = $1', v_saved.table_name, v_set, v_saved.id_column)
                USING v_saved.record_id;
        END IF;
    END LOOP;
    IF v_mode = 'rollback' THEN
        DELETE FROM public.sf_supplier_config_names_backup_20261116;
    END IF;
END;
$migration$;

SELECT config_id, flow_code, flow_name, form_key, version, status
FROM public.sys_workflow_config WHERE form_key IN (0, 4, 8) AND del_flag = '0' ORDER BY form_key, config_id;
SELECT rule_id, rule_code, rule_name, form_type, template, current_seq
FROM public.sys_form_code WHERE form_type IN (0, 4, 8) AND del_flag = '0' ORDER BY form_type, rule_id;
SELECT menu_id, menu_name, perms, component FROM public.sys_menu WHERE del_flag = '0' AND menu_type = 'C'
    AND (perms IN ('planManagement:nuclearQualityPlan:list', 'planManagement:witnessNotice:list')
        OR lower(trim(both '/' from replace(btrim(coalesce(component, '')), chr(92), '/')) COLLATE "C")
            IN ('planmanagement/nuclearqualityplan/index', 'planmanagement/witnessnotice/index'));
