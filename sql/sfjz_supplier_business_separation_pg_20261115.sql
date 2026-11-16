-- 供方核电质量计划、见证计划及通知单独立升级。
-- 在部署本批前后端代码前的维护窗口执行；执行前备份目标库。
-- 一个DO语句即一个原子事务，不依赖客户端逐条执行时的会话设置；失败不提交业务变更。
-- 若此前执行已使当前连接事务中止，请先单独执行ROLLBACK，再执行本文件。
-- 完成本脚本后执行 sfjz_supplier_config_names_pg_20261116.sql，统一厂内配置名称；已升级环境仅执行该增量脚本。
-- 默认升级；回滚时只把下方v_mode的'upgrade'改为'rollback'，原配置不改动。
DO $migration$
DECLARE
    v_key constant text := 'supplier-business-separation-20261115';
    v_mode constant text := 'upgrade';
    v_step text := '准备迁移备份表';
    v_error_message text;
    v_error_state text;
    v_published_json jsonb;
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
    CREATE TABLE IF NOT EXISTS public.sf_supplier_separation_backup_20261115 (
        migration_key varchar(100) PRIMARY KEY,
        backup_json jsonb NOT NULL,
        create_time timestamp NOT NULL DEFAULT localtimestamp
    );
    COMMENT ON TABLE public.sf_supplier_separation_backup_20261115 IS '供方业务拆分迁移前快照及回滚清单，不参与业务查询';
    PERFORM pg_advisory_xact_lock(hashtext(v_key));
    SELECT backup_json INTO v_backup FROM public.sf_supplier_separation_backup_20261115 WHERE migration_key = v_key FOR UPDATE;
    v_first := v_backup IS NULL;
    -- 升级及回滚都阻止并发写入，避免检查通过后又产生供方数据或覆盖历史分类。
    LOCK TABLE public.sf_nuclear_quality_plan, public.sf_supplier_witness_plan, public.sf_witness_notice,
        public.sys_workflow_instance, public.sys_menu, public.sys_role_menu, public.sys_workflow_config,
        public.sys_workflow_config_snapshot, public.sys_form_code IN SHARE ROW EXCLUSIVE MODE;

    IF v_mode = 'rollback' THEN
        v_step := '回滚保护检查';
        IF v_first THEN RAISE EXCEPTION '缺少本次迁移前快照，不能自动回滚'; END IF;
        IF EXISTS (SELECT 1 FROM public.sf_nuclear_quality_plan WHERE plan_scope = 1)
            OR EXISTS (SELECT 1 FROM public.sys_workflow_instance WHERE form_key = 8)
            OR EXISTS (SELECT 1 FROM public.sf_supplier_witness_plan WHERE source_plan_id IS NOT NULL OR nullif(product_type, '') IS NOT NULL)
            OR EXISTS (SELECT 1 FROM public.sf_witness_notice WHERE notice_id > coalesce((v_backup->>'notice_max_id')::bigint, 0)
                AND (supplier_plan_id IS NOT NULL OR category_type = 1))
        THEN RAISE EXCEPTION '已产生供方新增业务或流程数据，拒绝删除结构；请使用升级前备份制定恢复方案'; END IF;
        IF EXISTS (SELECT 1 FROM public.sys_workflow_config WHERE config_id = (v_backup->>'config_id')::bigint AND update_time IS NOT NULL)
            OR EXISTS (SELECT 1 FROM public.sys_workflow_config_snapshot WHERE config_id = (v_backup->>'config_id')::bigint
                AND snapshot_id <> (v_backup->>'snapshot_id')::bigint)
            OR EXISTS (SELECT 1 FROM public.sys_form_code WHERE rule_id = (v_backup->>'rule_id')::bigint AND update_time IS NOT NULL)
        THEN RAISE EXCEPTION '供方流程或编号规则已使用或修改，拒绝自动删除配置'; END IF;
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
        DROP INDEX IF EXISTS public.uk_supplier_nuclear_business_version;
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

    v_step := '读取厂内核电质量计划菜单（权限标识或原业务组件）';
    -- 沿用原菜单升级脚本的“权限或组件”定位；不依赖名称、不新造厂内菜单。
    SELECT * INTO STRICT v_old_quality FROM public.sys_menu m WHERE m.del_flag = '0' AND m.menu_type = 'C'
        AND (m.perms = 'planManagement:nuclearQualityPlan:list'
            OR lower(trim(both '/' from replace(btrim(coalesce(m.component, '')), chr(92), '/')) COLLATE "C")
                = 'planmanagement/nuclearqualityplan/index');
    v_step := '读取厂内见证通知单菜单（权限标识或原业务组件）';
    SELECT * INTO STRICT v_old_notice FROM public.sys_menu m WHERE m.del_flag = '0' AND m.menu_type = 'C'
        AND (m.perms = 'planManagement:witnessNotice:list'
            OR lower(trim(both '/' from replace(btrim(coalesce(m.component, '')), chr(92), '/')) COLLATE "C")
                = 'planmanagement/witnessnotice/index');
    v_step := '读取供方见证计划菜单（权限标识或原业务组件）';
    SELECT * INTO STRICT v_supplier FROM public.sys_menu m WHERE m.del_flag = '0' AND m.menu_type = 'C'
        AND (m.perms = 'planManagement:supplierWitnessPlan:list'
            OR lower(trim(both '/' from replace(btrim(coalesce(m.component, '')), chr(92), '/')) COLLATE "C")
                = 'planmanagement/supplierwitnessplan/index');
    -- 在任何业务结构、菜单或权限写入前明确检查全部复制来源。
    IF NOT EXISTS (SELECT 1 FROM public.sys_workflow_config WHERE form_key = 8 AND del_flag = '0') THEN
        v_step := '读取原启用的见证通知流程（sys_workflow_config.form_key=4，status=0）';
        SELECT * INTO STRICT v_config FROM public.sys_workflow_config WHERE form_key = 4 AND status::text = '0' AND del_flag = '0';
        IF v_config.form_type IS DISTINCT FROM v_old_notice.menu_id THEN
            RAISE EXCEPTION '原通知流程config_id=%的菜单绑定%与实际原通知菜单%不一致',
                v_config.config_id, v_config.form_type, v_old_notice.menu_id;
        END IF;
        v_step := format('读取原见证通知流程的已发布快照（config_id=%s）', v_config.config_id);
        SELECT * INTO STRICT v_snapshot FROM public.sys_workflow_config_snapshot WHERE config_id = v_config.config_id
            AND del_flag = '0' ORDER BY snapshot_id DESC LIMIT 1;
        IF v_snapshot.form_key IS DISTINCT FROM 4 OR v_snapshot.form_type IS DISTINCT FROM v_old_notice.menu_id THEN
            RAISE EXCEPTION '原通知发布快照snapshot_id=%的表单或菜单绑定不一致', v_snapshot.snapshot_id;
        END IF;
        v_published_json := v_snapshot.config_snapshot::jsonb;
        IF jsonb_typeof(v_published_json->'nodes') IS DISTINCT FROM 'array' THEN
            RAISE EXCEPTION '原通知发布快照snapshot_id=%缺少有效nodes数组', v_snapshot.snapshot_id;
        END IF;
        IF jsonb_array_length(v_published_json->'nodes') = 0 THEN
            RAISE EXCEPTION '原通知发布快照snapshot_id=%没有流程节点', v_snapshot.snapshot_id;
        END IF;
        IF EXISTS (SELECT 1 FROM public.sys_workflow_config WHERE flow_code = 'WF_GFJZTZD' AND del_flag = '0') THEN
            RAISE EXCEPTION '供方通知流程编码已被其它业务占用';
        END IF;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM public.sys_form_code WHERE form_type = 8 AND del_flag = '0') THEN
        v_step := '读取原启用的见证通知编号规则（sys_form_code.form_type=4，status=0）';
        SELECT * INTO STRICT v_rule FROM public.sys_form_code WHERE form_type = 4 AND status::text = '0' AND del_flag = '0';
        IF v_rule.template IS NULL OR v_rule.template COLLATE "C" !~ '\{SEQ(:[0-9]+)?\}' THEN
            RAISE EXCEPTION '原通知编号规则rule_id=%没有有效流水号占位符', v_rule.rule_id;
        END IF;
        IF EXISTS (SELECT 1 FROM public.sys_form_code WHERE rule_code = 'GFJZTZ_CODE' AND del_flag = '0') THEN
            RAISE EXCEPTION '供方通知编号规则编码已被其它业务占用';
        END IF;
    END IF;
    v_step := '校验历史来源和已有供方配置';
    IF EXISTS (SELECT 1 FROM public.sf_witness_notice WHERE internal_plan_id IS NOT NULL AND supplier_plan_id IS NOT NULL)
    THEN RAISE EXCEPTION '存在同时关联厂内和供方计划的通知单，请先核实异常来源'; END IF;
    IF EXISTS (SELECT 1 FROM public.sys_menu WHERE del_flag = '0' AND perms IN (
        'planManagement:supplierNuclearQualityPlan:list', 'planManagement:supplierWitnessNotice:list')
        GROUP BY perms HAVING count(*) > 1)
    THEN RAISE EXCEPTION '供方菜单权限标识重复，请先核实冲突菜单'; END IF;
    IF v_first AND (EXISTS (SELECT 1 FROM public.sys_menu WHERE del_flag = '0' AND perms IN (
            'planManagement:supplierNuclearQualityPlan:list', 'planManagement:supplierWitnessNotice:list'))
        OR EXISTS (SELECT 1 FROM public.sys_workflow_config WHERE form_key = 8 AND del_flag = '0')
        OR EXISTS (SELECT 1 FROM public.sys_form_code WHERE form_type = 8 AND del_flag = '0'))
    THEN RAISE EXCEPTION '发现无本次迁移快照的供方菜单、流程或编号配置，拒绝覆盖；请核实已有配置'; END IF;

    v_step := '保存迁移前快照';
    IF v_first THEN
        SELECT jsonb_build_object(
            'menus', (SELECT coalesce(jsonb_agg(to_jsonb(m)), '[]') FROM public.sys_menu m
                WHERE parent_id = v_supplier.parent_id OR menu_id IN (v_old_quality.menu_id, v_old_notice.menu_id)),
            'notices', (SELECT coalesce(jsonb_agg(jsonb_build_object('notice_id', notice_id, 'category_type', category_type,
                'supplier_witness', supplier_witness, 'version', version)), '[]') FROM public.sf_witness_notice
                WHERE category_type IS DISTINCT FROM CASE WHEN supplier_plan_id IS NOT NULL THEN 1
                    WHEN internal_plan_id IS NOT NULL THEN 0 ELSE coalesce(category_type, supplier_witness, 0) END
                    OR supplier_witness IS DISTINCT FROM CASE WHEN supplier_plan_id IS NOT NULL THEN 1
                    WHEN internal_plan_id IS NOT NULL THEN 0 ELSE coalesce(category_type, supplier_witness, 0) END),
            'created_columns', (SELECT coalesce(jsonb_agg(to_jsonb(columns)), '[]') FROM (VALUES
                ('sf_nuclear_quality_plan', 'plan_scope'), ('sf_supplier_witness_plan', 'product_type'),
                ('sf_supplier_witness_plan', 'source_plan_id'), ('sf_supplier_witness_plan', 'source_row_key'),
                ('sf_supplier_witness_plan', 'source_snapshot_json')) columns(table_name, column_name)
                WHERE NOT EXISTS (SELECT 1 FROM information_schema.columns c WHERE c.table_schema = 'public'
                    AND c.table_name = columns.table_name AND c.column_name = columns.column_name)),
            'created_menus', '[]'::jsonb
            , 'notice_max_id', (SELECT coalesce(max(notice_id), 0) FROM public.sf_witness_notice)
        ) INTO v_backup;
        INSERT INTO public.sf_supplier_separation_backup_20261115(migration_key, backup_json) VALUES(v_key, v_backup);
    END IF;

    v_step := '新增供方范围及来源快照字段';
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
    CREATE UNIQUE INDEX IF NOT EXISTS uk_supplier_nuclear_business_version ON public.sf_nuclear_quality_plan(project_name, plan_no, revision) WHERE plan_scope = 1 AND del_flag = '0';
    CREATE INDEX IF NOT EXISTS idx_supplier_nuclear_scope_latest ON public.sf_nuclear_quality_plan(plan_scope, del_flag, next_plan_id, plan_id DESC);
    CREATE INDEX IF NOT EXISTS idx_supplier_witness_nuclear_source ON public.sf_supplier_witness_plan(source_plan_id, source_row_key, del_flag);

    v_step := '规范历史通知分类';
    UPDATE public.sf_witness_notice SET category_type = CASE WHEN supplier_plan_id IS NOT NULL THEN 1
        WHEN internal_plan_id IS NOT NULL THEN 0 ELSE coalesce(category_type, supplier_witness, 0) END
        WHERE category_type IS DISTINCT FROM CASE WHEN supplier_plan_id IS NOT NULL THEN 1
        WHEN internal_plan_id IS NOT NULL THEN 0 ELSE coalesce(category_type, supplier_witness, 0) END;
    UPDATE public.sf_witness_notice SET supplier_witness = category_type WHERE supplier_witness IS DISTINCT FROM category_type;

    FOR v_pair IN SELECT * FROM (VALUES
        (v_old_quality.menu_id, 'supplierNuclearQualityPlan', '供方核电质量计划'),
        (v_old_notice.menu_id, 'supplierWitnessNotice', '供方见证通知单')) pairs(source_id, module, title)
    LOOP
        v_step := '复制' || v_pair.title || '菜单、按钮和角色权限';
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
                    'menu_id', v_next, 'menu_name', v_name || regexp_replace(v_child.menu_name COLLATE "C", '^.*(查询|新增|修改|删除|导入|导出|复制)$', '\1'),
                    'parent_id', v_target, 'perms', v_permission, 'create_by', 'admin', 'create_time', localtimestamp,
                    'update_by', '', 'update_time', NULL, 'remark', v_key))).*;
                v_created := array_append(v_created, v_next);
            END IF;
        END LOOP;
        -- 部分历史页面菜单直接以query作入口，没有独立查询按钮，仍须保留其详情权限。
        IF split_part(coalesce(v_source.perms, ''), ':', 3) = 'query'
            AND NOT EXISTS (SELECT 1 FROM public.sys_menu WHERE perms = 'planManagement:' || v_module || ':query' AND del_flag = '0') THEN
            SELECT coalesce(max(menu_id), 0) + 1 INTO v_next FROM public.sys_menu;
            INSERT INTO public.sys_menu SELECT (jsonb_populate_record(NULL::public.sys_menu, to_jsonb(v_source) || jsonb_build_object(
                'menu_id', v_next, 'menu_name', v_name || '查询', 'parent_id', v_target, 'order_num', 1,
                'path', '#', 'component', '', 'route_name', '', 'query', '', 'menu_type', 'F',
                'perms', 'planManagement:' || v_module || ':query', 'create_by', 'admin', 'create_time', localtimestamp,
                'update_by', '', 'update_time', NULL, 'remark', v_key))).*;
            v_created := array_append(v_created, v_next);
        END IF;
        IF split_part(coalesce(v_source.perms, ''), ':', 3) = 'query'
            AND NOT EXISTS (SELECT 1 FROM public.sys_menu WHERE parent_id = v_target AND menu_type = 'F'
                AND perms = 'planManagement:' || v_module || ':query' AND del_flag = '0')
        THEN RAISE EXCEPTION '历史菜单查询权限的目标按钮缺失或归属冲突：%', v_name; END IF;
        IF EXISTS (SELECT 1 FROM public.sys_menu original
            WHERE original.parent_id = v_source.menu_id AND original.menu_type = 'F' AND original.del_flag = '0'
                AND (v_module = 'supplierWitnessNotice' OR split_part(original.perms, ':', 3)
                    IN ('query', 'add', 'edit', 'remove', 'import', 'export', 'copy'))
                AND NOT EXISTS (SELECT 1 FROM public.sys_menu target WHERE target.del_flag = '0'
                    AND target.parent_id = v_target AND target.menu_type = 'F'
                    AND target.perms = 'planManagement:' || v_module || ':' || split_part(original.perms, ':', 3)))
        THEN RAISE EXCEPTION '供方菜单按钮遗漏或归属冲突：%', v_name; END IF;
        IF v_first THEN
            INSERT INTO public.sys_role_menu(role_id, menu_id)
            SELECT DISTINCT roles.role_id, target.menu_id FROM public.sys_menu original
            JOIN public.sys_role_menu roles ON roles.menu_id = original.menu_id
            JOIN public.sys_menu target ON target.del_flag = '0' AND (
                (original.menu_id = v_source.menu_id AND target.menu_id = v_target)
                OR (target.parent_id = v_target AND split_part(coalesce(original.perms, ''), ':', 3) <> ''
                    AND target.perms = 'planManagement:' || v_module || ':' || split_part(original.perms, ':', 3)))
            WHERE (original.menu_id = v_source.menu_id OR original.parent_id = v_source.menu_id) AND original.del_flag = '0'
            ON CONFLICT DO NOTHING;
            IF EXISTS (SELECT 1 FROM public.sys_menu original
                JOIN public.sys_role_menu roles ON roles.menu_id = original.menu_id
                JOIN public.sys_menu target ON target.del_flag = '0' AND (
                    (original.menu_id = v_source.menu_id AND target.menu_id = v_target)
                    OR (target.parent_id = v_target AND split_part(coalesce(original.perms, ''), ':', 3) <> ''
                        AND target.perms = 'planManagement:' || v_module || ':' || split_part(original.perms, ':', 3)))
                WHERE (original.menu_id = v_source.menu_id OR original.parent_id = v_source.menu_id) AND original.del_flag = '0'
                    AND NOT EXISTS (SELECT 1 FROM public.sys_role_menu assigned
                        WHERE assigned.role_id = roles.role_id AND assigned.menu_id = target.menu_id))
            THEN RAISE EXCEPTION '供方菜单角色权限复制核验失败：%', v_name; END IF;
        END IF;
        INSERT INTO public.sf_dict_ref(dict_id, menu_id, create_by)
        SELECT dict_id, v_target, 'admin' FROM (
            SELECT dict_id FROM public.sf_dict_ref WHERE menu_id = v_source.menu_id
            UNION SELECT dict_id FROM public.sf_dict_type WHERE menu_id = v_source.menu_id AND del_flag = '0'
            UNION SELECT dict_id FROM public.sf_dict_type WHERE v_module = 'supplierWitnessNotice'
                AND dict_type IN ('customer_witness_process', 'customer_witness_point') AND del_flag = '0'
        ) dictionaries WHERE TRUE ON CONFLICT DO NOTHING;
    END LOOP;

    v_step := '补齐供方选点和下发通知的菜单角色权限';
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
        -- 保留供方计划原有“下发通知单”角色的目标菜单及详情入口，不额外授予编辑、导出或流程办理权。
        INSERT INTO public.sys_role_menu(role_id, menu_id)
        SELECT DISTINCT source.role_id, target.menu_id FROM public.sys_role_menu source
        JOIN public.sys_menu original ON original.menu_id = source.menu_id
            AND original.perms = 'planManagement:supplierWitnessPlan:notice' AND original.del_flag = '0'
        CROSS JOIN public.sys_menu target WHERE target.del_flag = '0' AND target.perms IN (
            'planManagement:supplierWitnessNotice:list', 'planManagement:supplierWitnessNotice:query')
        ON CONFLICT DO NOTHING;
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

    v_step := '复制供方见证通知独立流程及发布快照';
    IF NOT EXISTS (SELECT 1 FROM public.sys_workflow_config WHERE form_key = 8 AND del_flag = '0') THEN
        SELECT coalesce(max(config_id), 0) + 1 INTO v_config_id FROM public.sys_workflow_config;
        SELECT coalesce(max(snapshot_id), 0) + 1 INTO v_snapshot_id FROM public.sys_workflow_config_snapshot;
        INSERT INTO public.sys_workflow_config SELECT (jsonb_populate_record(NULL::public.sys_workflow_config, to_jsonb(v_config) || jsonb_build_object(
            'config_id', v_config_id, 'flow_code', 'WF_GFJZTZD', 'flow_name', '供方见证通知单',
            'form_type', v_notice_menu, 'form_key', 8, 'version', v_version, 'status', 0,
            'manager_user_id', v_snapshot.manager_user_id, 'manager_user_name', v_snapshot.manager_user_name,
            'config_json', v_snapshot.config_snapshot, 'config_fingerprint', v_snapshot.config_fingerprint,
            'create_by', 'admin', 'create_time', localtimestamp, 'update_by', '', 'update_time', NULL, 'remark', v_key))).*;
        INSERT INTO public.sys_workflow_config_snapshot SELECT (jsonb_populate_record(NULL::public.sys_workflow_config_snapshot, to_jsonb(v_snapshot) || jsonb_build_object(
            'snapshot_id', v_snapshot_id, 'config_id', v_config_id, 'flow_code', 'WF_GFJZTZD',
            'flow_name', '供方见证通知单', 'form_type', v_notice_menu, 'form_key', 8, 'version', v_version,
            'create_by', 'admin', 'create_time', localtimestamp, 'remark', v_key))).*;
    END IF;
    v_step := '复制供方见证通知独立编号规则';
    IF NOT EXISTS (SELECT 1 FROM public.sys_form_code WHERE form_type = 8 AND del_flag = '0') THEN
        SELECT coalesce(max(rule_id), 0) + 1 INTO v_rule_id FROM public.sys_form_code;
        INSERT INTO public.sys_form_code SELECT (jsonb_populate_record(NULL::public.sys_form_code, to_jsonb(v_rule) || jsonb_build_object(
            'rule_id', v_rule_id, 'rule_code', 'GFJZTZ_CODE', 'rule_name', '供方见证通知单编号', 'form_type', 8,
            'template', 'GF-' || v_rule.template, 'current_seq', v_rule.start_seq, 'create_by', 'admin',
            'create_time', localtimestamp, 'update_by', '', 'update_time', NULL, 'remark', v_key))).*;
    END IF;

    v_step := '保存迁移清单并核验菜单、流程及序列';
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
    IF NOT EXISTS (SELECT 1 FROM public.sys_menu q JOIN public.sys_menu p ON p.menu_id = v_supplier.menu_id
        JOIN public.sys_menu n ON n.menu_id = v_notice_menu WHERE q.menu_id = v_quality_menu
        AND q.parent_id = p.parent_id AND n.parent_id = p.parent_id
        AND q.order_num + 1 = p.order_num AND p.order_num + 1 = n.order_num
        AND q.component = 'planManagement/supplierNuclearQualityPlan/index'
        AND n.component = 'planManagement/supplierWitnessNotice/index')
    THEN RAISE EXCEPTION '供方菜单归属、路由或连续排序核验失败'; END IF;
    RAISE NOTICE '供方业务升级完成。请部署对应前后端版本并重新登录以刷新菜单权限。';
EXCEPTION WHEN OTHERS THEN
    GET STACKED DIAGNOSTICS v_error_message = MESSAGE_TEXT, v_error_state = RETURNED_SQLSTATE;
    RAISE EXCEPTION USING ERRCODE = 'P0001',
        MESSAGE = format('供方业务升级失败【%s】：%s（SQLSTATE=%s）', v_step, v_error_message, v_error_state),
        HINT = '本次DO中的结构和业务变更已回滚；P0002表示该步骤缺少来源记录，P0003表示来源记录重复。';
END;
$migration$;

-- 只读核验结果；回滚分支不要求新增菜单仍存在。
SELECT menu_id, menu_name, parent_id, order_num, path, component, perms FROM public.sys_menu
WHERE del_flag = '0' AND menu_type = 'C' AND perms IN ('planManagement:nuclearQualityPlan:list',
    'planManagement:witnessNotice:list', 'planManagement:supplierWitnessPlan:list',
    'planManagement:supplierNuclearQualityPlan:list', 'planManagement:supplierWitnessNotice:list')
    OR (del_flag = '0' AND menu_type = 'C'
        AND lower(trim(both '/' from replace(btrim(coalesce(component, '')), chr(92), '/')) COLLATE "C")
            IN ('planmanagement/nuclearqualityplan/index', 'planmanagement/witnessnotice/index', 'planmanagement/supplierwitnessplan/index'))
ORDER BY parent_id, order_num;
SELECT config_id, flow_code, flow_name, form_key, form_type, version, status FROM public.sys_workflow_config WHERE form_key IN (4, 8) AND del_flag = '0';
SELECT rule_id, rule_code, rule_name, form_type, template, current_seq, status FROM public.sys_form_code WHERE form_type IN (4, 8) AND del_flag = '0';
