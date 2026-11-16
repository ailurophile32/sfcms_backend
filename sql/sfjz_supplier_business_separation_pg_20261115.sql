-- 供方核电质量计划、见证计划及通知单独立升级。
-- 在部署本批前后端代码前的维护窗口执行；执行前备份目标库。
-- 普通 PostgreSQL SQL 客户端即可整份执行，无外部文件或 psql 元命令依赖。
-- 默认升级；只有明确需要回滚且通过保护条件时，才将下一行改成 'rollback'。
BEGIN;
SET LOCAL sfjzcms.supplier_separation_mode = 'upgrade';

CREATE TABLE IF NOT EXISTS public.sf_supplier_separation_backup_20261115 (
    migration_key varchar(100) PRIMARY KEY,
    backup_json jsonb NOT NULL,
    create_time timestamp NOT NULL DEFAULT localtimestamp
);
COMMENT ON TABLE public.sf_supplier_separation_backup_20261115 IS '供方业务拆分迁移前快照及回滚清单，不参与业务查询';

DO $migration$
DECLARE
    v_key constant text := 'supplier-business-separation-20261115';
    v_mode text := current_setting('sfjzcms.supplier_separation_mode');
    v_backup jsonb;
    v_first boolean;
    v_source public.sys_menu%ROWTYPE;
    v_child public.sys_menu%ROWTYPE;
    v_supplier public.sys_menu%ROWTYPE;
    v_old_quality public.sys_menu%ROWTYPE;
    v_old_notice public.sys_menu%ROWTYPE;
    v_config public.sys_workflow_config%ROWTYPE;
    v_snapshot public.sys_workflow_config_snapshot%ROWTYPE;
    v_rule public.sys_form_code%ROWTYPE;
    v_target bigint;
    v_quality_menu bigint;
    v_notice_menu bigint;
    v_config_id bigint;
    v_snapshot_id bigint;
    v_rule_id bigint;
    v_next bigint;
    v_permission text;
    v_name text;
    v_module text;
    v_sequence text;
    v_version text := to_char(current_timestamp AT TIME ZONE 'Asia/Shanghai', 'YY.MM.') || '1';
    v_created bigint[] := ARRAY[]::bigint[];
    v_pair record;
BEGIN
    PERFORM pg_advisory_xact_lock(hashtext(v_key));
    SELECT backup_json INTO v_backup FROM public.sf_supplier_separation_backup_20261115 WHERE migration_key = v_key FOR UPDATE;
    v_first := v_backup IS NULL;

    IF v_mode = 'rollback' THEN
        IF v_first THEN RAISE EXCEPTION '缺少本次迁移前快照，不能自动回滚'; END IF;
        IF EXISTS (SELECT 1 FROM public.sf_nuclear_quality_plan WHERE plan_scope = 1)
            OR EXISTS (SELECT 1 FROM public.sys_workflow_instance WHERE form_key = 8)
            OR EXISTS (SELECT 1 FROM public.sf_supplier_witness_plan WHERE source_plan_id IS NOT NULL OR nullif(product_type, '') IS NOT NULL)
        THEN RAISE EXCEPTION '已产生供方新增业务或流程数据，拒绝删除结构；请使用升级前备份制定恢复方案'; END IF;
        IF EXISTS (SELECT 1 FROM jsonb_array_elements(v_backup->'notices') saved
            JOIN public.sf_witness_notice n ON n.notice_id = (saved->>'notice_id')::bigint
            WHERE n.version IS DISTINCT FROM (saved->>'version')::integer)
        THEN RAISE EXCEPTION '历史通知在升级后已被修改，拒绝自动恢复旧分类'; END IF;

        DELETE FROM public.sys_workflow_config_snapshot WHERE snapshot_id = (v_backup->>'snapshot_id')::bigint;
        DELETE FROM public.sys_workflow_config WHERE config_id = (v_backup->>'config_id')::bigint;
        DELETE FROM public.sys_form_code WHERE rule_id = (v_backup->>'rule_id')::bigint;
        DELETE FROM public.sys_role_menu WHERE menu_id IN (SELECT value::bigint FROM jsonb_array_elements_text(v_backup->'created_menus'));
        DELETE FROM public.sf_dict_ref WHERE menu_id IN (SELECT value::bigint FROM jsonb_array_elements_text(v_backup->'created_menus'));
        DELETE FROM public.sys_menu WHERE menu_id IN (SELECT value::bigint FROM jsonb_array_elements_text(v_backup->'created_menus'));
        UPDATE public.sys_menu m SET menu_name = saved->>'menu_name', order_num = (saved->>'order_num')::integer,
            parent_id = (saved->>'parent_id')::bigint
        FROM jsonb_array_elements(v_backup->'menus') saved WHERE m.menu_id = (saved->>'menu_id')::bigint;
        UPDATE public.sf_witness_notice n SET category_type = (saved->>'category_type')::smallint,
            supplier_witness = (saved->>'supplier_witness')::smallint
        FROM jsonb_array_elements(v_backup->'notices') saved WHERE n.notice_id = (saved->>'notice_id')::bigint;
        DROP INDEX IF EXISTS public.idx_supplier_nuclear_scope_latest;
        DROP INDEX IF EXISTS public.idx_supplier_witness_nuclear_source;
        FOR v_pair IN SELECT * FROM jsonb_to_recordset(v_backup->'created_columns') AS columns(table_name text, column_name text) LOOP
            EXECUTE format('ALTER TABLE public.%I DROP COLUMN %I', v_pair.table_name, v_pair.column_name);
        END LOOP;
        DELETE FROM public.sf_supplier_separation_backup_20261115 WHERE migration_key = v_key;
        RAISE NOTICE '已回滚；请同步回退前后端版本并重新登录。迁移备份表保留为空表。';
        RETURN;
    ELSIF v_mode <> 'upgrade' THEN
        RAISE EXCEPTION '未知操作模式：%', v_mode;
    END IF;

    LOCK TABLE public.sys_menu, public.sys_role_menu, public.sys_workflow_config,
        public.sys_workflow_config_snapshot, public.sys_form_code IN SHARE ROW EXCLUSIVE MODE;
    SELECT * INTO STRICT v_old_quality FROM public.sys_menu WHERE perms = 'planManagement:nuclearQualityPlan:list' AND del_flag = '0';
    SELECT * INTO STRICT v_old_notice FROM public.sys_menu WHERE perms = 'planManagement:witnessNotice:list' AND del_flag = '0';
    SELECT * INTO STRICT v_supplier FROM public.sys_menu WHERE perms = 'planManagement:supplierWitnessPlan:list' AND del_flag = '0';
    IF EXISTS (SELECT 1 FROM public.sf_witness_notice WHERE internal_plan_id IS NOT NULL AND supplier_plan_id IS NOT NULL)
    THEN RAISE EXCEPTION '存在同时关联厂内和供方计划的通知单，请先核实异常来源'; END IF;

    IF v_first THEN
        SELECT jsonb_build_object(
            'menus', (SELECT coalesce(jsonb_agg(to_jsonb(m)), '[]') FROM public.sys_menu m
                WHERE parent_id = v_supplier.parent_id OR menu_id IN (v_old_quality.menu_id, v_old_notice.menu_id)),
            'notices', (SELECT coalesce(jsonb_agg(jsonb_build_object('notice_id', notice_id, 'category_type', category_type,
                'supplier_witness', supplier_witness, 'version', version)), '[]') FROM public.sf_witness_notice),
            'created_columns', (SELECT coalesce(jsonb_agg(to_jsonb(columns)), '[]') FROM (VALUES
                ('sf_nuclear_quality_plan', 'plan_scope'), ('sf_supplier_witness_plan', 'product_type'),
                ('sf_supplier_witness_plan', 'source_plan_id'), ('sf_supplier_witness_plan', 'source_row_key'),
                ('sf_supplier_witness_plan', 'source_snapshot_json')) columns(table_name, column_name)
                WHERE NOT EXISTS (SELECT 1 FROM information_schema.columns c WHERE c.table_schema = 'public'
                    AND c.table_name = columns.table_name AND c.column_name = columns.column_name)),
            'created_menus', '[]'::jsonb
        ) INTO v_backup;
        INSERT INTO public.sf_supplier_separation_backup_20261115(migration_key, backup_json) VALUES(v_key, v_backup);
    END IF;

    ALTER TABLE public.sf_nuclear_quality_plan ADD COLUMN IF NOT EXISTS plan_scope smallint NOT NULL DEFAULT 0;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid = 'public.sf_nuclear_quality_plan'::regclass AND conname = 'ck_supplier_nuclear_scope') THEN
        ALTER TABLE public.sf_nuclear_quality_plan ADD CONSTRAINT ck_supplier_nuclear_scope CHECK (plan_scope IN (0, 1));
    END IF;
    ALTER TABLE public.sf_supplier_witness_plan ADD COLUMN IF NOT EXISTS product_type varchar(100);
    ALTER TABLE public.sf_supplier_witness_plan ADD COLUMN IF NOT EXISTS source_plan_id bigint;
    ALTER TABLE public.sf_supplier_witness_plan ADD COLUMN IF NOT EXISTS source_row_key varchar(200);
    ALTER TABLE public.sf_supplier_witness_plan ADD COLUMN IF NOT EXISTS source_snapshot_json jsonb;
    COMMENT ON COLUMN public.sf_nuclear_quality_plan.plan_scope IS '数据范围：0厂内、1供方，由业务入口设置';
    COMMENT ON COLUMN public.sf_supplier_witness_plan.product_type IS '供方产品类型业务快照，不依赖监造协议工号匹配';
    COMMENT ON COLUMN public.sf_supplier_witness_plan.source_plan_id IS '来源供方核电质量计划稳定ID；手工或Excel导入时为空';
    COMMENT ON COLUMN public.sf_supplier_witness_plan.source_row_key IS '生成时的来源明细及Ⅱ/B方W/H控制点标识';
    COMMENT ON COLUMN public.sf_supplier_witness_plan.source_snapshot_json IS '生成时冻结的来源版本、参与方、控制点及原始明细；升版不回写';
    CREATE INDEX IF NOT EXISTS idx_supplier_nuclear_scope_latest ON public.sf_nuclear_quality_plan(plan_scope, del_flag, next_plan_id, plan_id DESC);
    CREATE INDEX IF NOT EXISTS idx_supplier_witness_nuclear_source ON public.sf_supplier_witness_plan(source_plan_id, source_row_key, del_flag);

    UPDATE public.sf_witness_notice SET category_type = CASE WHEN supplier_plan_id IS NOT NULL THEN 1
        WHEN internal_plan_id IS NOT NULL THEN 0 ELSE coalesce(category_type, supplier_witness, 0) END;
    UPDATE public.sf_witness_notice SET supplier_witness = category_type WHERE supplier_witness IS DISTINCT FROM category_type;

    FOR v_pair IN SELECT * FROM (VALUES
        (v_old_quality.menu_id, 'supplierNuclearQualityPlan', '供方核电质量计划'),
        (v_old_notice.menu_id, 'supplierWitnessNotice', '供方见证通知单')) pairs(source_id, module, title)
    LOOP
        SELECT * INTO STRICT v_source FROM public.sys_menu WHERE menu_id = v_pair.source_id;
        v_module := v_pair.module; v_name := v_pair.title;
        v_permission := 'planManagement:' || v_module || ':list';
        SELECT menu_id INTO v_target FROM public.sys_menu WHERE perms = v_permission AND del_flag = '0';
        IF v_target IS NULL THEN
            SELECT coalesce(max(menu_id), 0) + 1 INTO v_target FROM public.sys_menu;
            INSERT INTO public.sys_menu SELECT (jsonb_populate_record(NULL::public.sys_menu, to_jsonb(v_source) || jsonb_build_object(
                'menu_id', v_target, 'menu_name', v_name, 'parent_id', v_supplier.parent_id,
                'path', v_module, 'component', 'planManagement/' || v_module || '/index', 'route_name', '',
                'query', '', 'perms', v_permission, 'create_by', 'admin', 'create_time', localtimestamp,
                'update_by', '', 'update_time', NULL, 'remark', v_key))).*;
            v_created := array_append(v_created, v_target);
        END IF;
        IF v_module = 'supplierNuclearQualityPlan' THEN v_quality_menu := v_target; ELSE v_notice_menu := v_target; END IF;
        FOR v_child IN SELECT * FROM public.sys_menu WHERE parent_id = v_source.menu_id AND menu_type = 'F' AND del_flag = '0'
            AND (v_module = 'supplierWitnessNotice' OR split_part(perms, ':', 3) IN ('query', 'add', 'edit', 'remove', 'import', 'export', 'copy'))
            ORDER BY order_num, menu_id
        LOOP
            v_permission := 'planManagement:' || v_module || ':' || split_part(v_child.perms, ':', 3);
            IF NOT EXISTS (SELECT 1 FROM public.sys_menu WHERE perms = v_permission AND del_flag = '0') THEN
                SELECT coalesce(max(menu_id), 0) + 1 INTO v_next FROM public.sys_menu;
                INSERT INTO public.sys_menu SELECT (jsonb_populate_record(NULL::public.sys_menu, to_jsonb(v_child) || jsonb_build_object(
                    'menu_id', v_next, 'menu_name', v_name || regexp_replace(v_child.menu_name, '^.*(查询|新增|修改|删除|导入|导出|复制)$', '\1'),
                    'parent_id', v_target, 'perms', v_permission, 'create_by', 'admin', 'create_time', localtimestamp,
                    'update_by', '', 'update_time', NULL, 'remark', v_key))).*;
                v_created := array_append(v_created, v_next);
            END IF;
        END LOOP;
        IF v_first THEN
            INSERT INTO public.sys_role_menu(role_id, menu_id)
            SELECT DISTINCT roles.role_id, target.menu_id FROM public.sys_menu original
            JOIN public.sys_role_menu roles ON roles.menu_id = original.menu_id
            JOIN public.sys_menu target ON target.perms = replace(original.perms,
                'planManagement:' || split_part(v_source.perms, ':', 2) || ':', 'planManagement:' || v_module || ':') AND target.del_flag = '0'
            WHERE (original.menu_id = v_source.menu_id OR original.parent_id = v_source.menu_id) AND original.del_flag = '0'
            ON CONFLICT DO NOTHING;
        END IF;
        INSERT INTO public.sf_dict_ref(dict_id, menu_id, create_by)
        SELECT dict_id, v_target, 'admin' FROM (
            SELECT dict_id FROM public.sf_dict_ref WHERE menu_id = v_source.menu_id
            UNION SELECT dict_id FROM public.sf_dict_type WHERE menu_id = v_source.menu_id AND del_flag = '0'
            UNION SELECT dict_id FROM public.sf_dict_type WHERE v_module = 'supplierWitnessNotice'
                AND dict_type IN ('customer_witness_process', 'customer_witness_point') AND del_flag = '0'
        ) dictionaries ON CONFLICT DO NOTHING;
    END LOOP;

    v_permission := 'planManagement:supplierWitnessPlan:createFromNuclear';
    IF NOT EXISTS (SELECT 1 FROM public.sys_menu WHERE perms = v_permission AND del_flag = '0') THEN
        SELECT coalesce(max(menu_id), 0) + 1 INTO v_next FROM public.sys_menu;
        INSERT INTO public.sys_menu SELECT (jsonb_populate_record(NULL::public.sys_menu, to_jsonb(v_supplier) || jsonb_build_object(
            'menu_id', v_next, 'menu_name', '从供方核电质量计划选取', 'parent_id', v_supplier.menu_id,
            'path', '#', 'component', '', 'route_name', '', 'query', '', 'menu_type', 'F', 'perms', v_permission,
            'create_by', 'admin', 'create_time', localtimestamp, 'remark', v_key))).*;
        v_created := array_append(v_created, v_next);
    END IF;
    IF v_first THEN
        INSERT INTO public.sys_role_menu(role_id, menu_id)
        SELECT role_id, (SELECT menu_id FROM public.sys_menu WHERE perms = v_permission AND del_flag = '0')
        FROM public.sys_role_menu WHERE menu_id IN (SELECT menu_id FROM public.sys_menu
            WHERE perms = 'planManagement:supplierWitnessPlan:add' AND del_flag = '0') ON CONFLICT DO NOTHING;
    END IF;
    UPDATE public.sys_menu SET menu_name = '厂内核电质量计划' WHERE menu_id = v_old_quality.menu_id;
    UPDATE public.sys_menu SET menu_name = '厂内见证通知单' WHERE menu_id = v_old_notice.menu_id;
    -- 保持其它菜单相对次序，把供方质量计划、见证计划、通知单作为一个连续组。
    WITH ranks AS (
        SELECT menu_id, row_number() OVER (ORDER BY
            CASE WHEN menu_id IN (v_quality_menu, v_notice_menu) THEN v_supplier.order_num ELSE order_num END,
            CASE WHEN menu_id = v_quality_menu THEN 0 WHEN menu_id = v_supplier.menu_id THEN 1 WHEN menu_id = v_notice_menu THEN 2 ELSE 3 END,
            menu_id) AS position
        FROM public.sys_menu WHERE parent_id = v_supplier.parent_id AND del_flag = '0'
    ) UPDATE public.sys_menu m SET order_num = ranks.position FROM ranks WHERE m.menu_id = ranks.menu_id;

    IF NOT EXISTS (SELECT 1 FROM public.sys_workflow_config WHERE form_key = 8 AND del_flag = '0') THEN
        SELECT * INTO STRICT v_config FROM public.sys_workflow_config WHERE form_key = 4 AND status::text = '0' AND del_flag = '0';
        SELECT * INTO STRICT v_snapshot FROM public.sys_workflow_config_snapshot WHERE config_id = v_config.config_id AND del_flag = '0' ORDER BY snapshot_id DESC LIMIT 1;
        SELECT coalesce(max(config_id), 0) + 1 INTO v_config_id FROM public.sys_workflow_config;
        SELECT coalesce(max(snapshot_id), 0) + 1 INTO v_snapshot_id FROM public.sys_workflow_config_snapshot;
        IF EXISTS (SELECT 1 FROM public.sys_workflow_config WHERE flow_code = 'SUPPLIER_WITNESS_NOTICE' AND del_flag = '0') THEN
            RAISE EXCEPTION '供方通知流程编码已被其它业务占用';
        END IF;
        INSERT INTO public.sys_workflow_config SELECT (jsonb_populate_record(NULL::public.sys_workflow_config, to_jsonb(v_config) || jsonb_build_object(
            'config_id', v_config_id, 'flow_code', 'SUPPLIER_WITNESS_NOTICE', 'flow_name', '供方见证通知单',
            'form_type', v_notice_menu, 'form_key', 8, 'version', v_version, 'status', 0,
            'manager_user_id', v_snapshot.manager_user_id, 'manager_user_name', v_snapshot.manager_user_name,
            'config_json', v_snapshot.config_snapshot, 'config_fingerprint', v_snapshot.config_fingerprint,
            'create_by', 'admin', 'create_time', localtimestamp, 'update_by', '', 'update_time', NULL, 'remark', v_key))).*;
        INSERT INTO public.sys_workflow_config_snapshot SELECT (jsonb_populate_record(NULL::public.sys_workflow_config_snapshot, to_jsonb(v_snapshot) || jsonb_build_object(
            'snapshot_id', v_snapshot_id, 'config_id', v_config_id, 'flow_code', 'SUPPLIER_WITNESS_NOTICE',
            'flow_name', '供方见证通知单', 'form_type', v_notice_menu, 'form_key', 8, 'version', v_version,
            'create_by', 'admin', 'create_time', localtimestamp, 'remark', v_key))).*;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM public.sys_form_code WHERE form_type = 8 AND del_flag = '0') THEN
        SELECT * INTO STRICT v_rule FROM public.sys_form_code WHERE form_type = 4 AND status::text = '0' AND del_flag = '0';
        SELECT coalesce(max(rule_id), 0) + 1 INTO v_rule_id FROM public.sys_form_code;
        INSERT INTO public.sys_form_code SELECT (jsonb_populate_record(NULL::public.sys_form_code, to_jsonb(v_rule) || jsonb_build_object(
            'rule_id', v_rule_id, 'rule_code', 'SUPPLIER_WITNESS_NOTICE', 'rule_name', '供方见证通知单编号', 'form_type', 8,
            'template', 'GF-' || v_rule.template, 'current_seq', v_rule.start_seq, 'create_by', 'admin',
            'create_time', localtimestamp, 'update_by', '', 'update_time', NULL, 'remark', v_key))).*;
    END IF;

    IF v_first THEN
        UPDATE public.sf_supplier_separation_backup_20261115 SET backup_json = v_backup || jsonb_build_object(
            'created_menus', to_jsonb(v_created), 'config_id', v_config_id, 'snapshot_id', v_snapshot_id, 'rule_id', v_rule_id)
        WHERE migration_key = v_key;
    END IF;
    FOR v_pair IN SELECT * FROM (VALUES ('sys_menu', 'menu_id'), ('sys_workflow_config', 'config_id'),
        ('sys_workflow_config_snapshot', 'snapshot_id'), ('sys_form_code', 'rule_id')) ids(table_name, column_name)
    LOOP
        v_sequence := pg_get_serial_sequence('public.' || v_pair.table_name, v_pair.column_name);
        IF v_sequence IS NOT NULL THEN
            EXECUTE format('SELECT setval(%L, greatest((SELECT coalesce(max(%I), 1) FROM public.%I), (SELECT last_value FROM %s)), true)',
                v_sequence, v_pair.column_name, v_pair.table_name, v_sequence);
        END IF;
    END LOOP;
    IF NOT EXISTS (SELECT 1 FROM public.sys_workflow_config c JOIN public.sys_workflow_config_snapshot s ON s.config_id = c.config_id
        WHERE c.form_key = 8 AND c.form_type = v_notice_menu AND c.del_flag = '0' AND s.del_flag = '0')
    THEN RAISE EXCEPTION '供方流程与菜单、发布快照绑定核验失败'; END IF;
    RAISE NOTICE '供方业务升级完成。请部署对应前后端版本并重新登录以刷新菜单权限。';
END;
$migration$;
COMMIT;

-- 只读核验结果；回滚分支不要求新增菜单仍存在。
SELECT menu_id, menu_name, parent_id, order_num, path, component, perms FROM public.sys_menu
WHERE del_flag = '0' AND menu_type = 'C' AND perms IN ('planManagement:nuclearQualityPlan:list',
    'planManagement:witnessNotice:list', 'planManagement:supplierWitnessPlan:list',
    'planManagement:supplierNuclearQualityPlan:list', 'planManagement:supplierWitnessNotice:list') ORDER BY parent_id, order_num;
SELECT config_id, flow_name, form_key, form_type, version, status FROM public.sys_workflow_config WHERE form_key IN (4, 8) AND del_flag = '0';
SELECT rule_id, rule_name, form_type, template, current_seq, status FROM public.sys_form_code WHERE form_type IN (4, 8) AND del_flag = '0';
