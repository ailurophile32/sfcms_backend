\ir common.sql

\if :{?snapshot_sha256}
\else
\set snapshot_sha256 ''
\endif
\if :{?prechange_backup_sha256}
\else
\set prechange_backup_sha256 ''
\endif
\if :{?evidence_ref}
\else
\set evidence_ref ''
\endif
\if :{?rollback_dir}
\else
\set rollback_dir ''
\endif

SELECT (:'rollback_dir' ~ '^([A-Za-z]:)?/' AND :'rollback_dir' NOT IN ('/','//')) AS sfjz_backup_dir_ok
\gset
\if :sfjz_backup_dir_ok
\else
DO $$ BEGIN RAISE EXCEPTION '需指定受限客户端绝对目录 rollback_dir'; END $$;
\endif

CREATE TEMP TABLE sfjz_patch_evidence ON COMMIT DROP AS
SELECT lower(:'snapshot_sha256') AS digest, lower(:'prechange_backup_sha256') AS prechange_backup_digest,
       nullif(btrim(:'evidence_ref'),'') AS evidence_ref;

DO $$
DECLARE e record;
BEGIN
    SELECT * INTO STRICT e FROM pg_temp.sfjz_patch_evidence;
    IF e.prechange_backup_digest <> '' THEN
        IF (SELECT batch FROM pg_temp.sfjz_patch_scope) NOT IN ('2','3')
           OR e.prechange_backup_digest !~ '^[0-9a-f]{64}$' OR e.evidence_ref IS NULL OR e.digest <> '' THEN
            RAISE EXCEPTION '补更前备份模式仅允许批次 2、3，须提供本库备份 SHA-256 和验证记录';
        END IF;
        RETURN;
    END IF;
    IF e.digest !~ '^[0-9a-f]{64}$' OR e.evidence_ref IS NULL THEN
        RAISE EXCEPTION '需提供已核实且对应目标库的快照 SHA-256 和迁移/恢复证据编号';
    END IF;
    IF EXISTS (SELECT 1 FROM sfjz_migration.state WHERE id=1 AND
               (schema_version<>1 OR source_database<>'sfjzcms_dev' OR NOT data_verified OR snapshot_sha256<>e.digest))
       OR ((SELECT batch FROM pg_temp.sfjz_patch_scope)<>'1' AND
           NOT EXISTS (SELECT 1 FROM sfjz_migration.state WHERE id=1)) THEN
        RAISE EXCEPTION '目标库迁移校验记录不存在或与证据不一致';
    END IF;
END $$;

SELECT pg_temp.sfjz_capture('pg_temp.sfjz_patch_before');
CREATE TEMP TABLE sfjz_patch_settings (name text PRIMARY KEY, old_value text, new_value text NOT NULL)
ON COMMIT DROP;

\if :sfjz_b1
\ir application-access.sql

INSERT INTO sfjz_migration.state(id,schema_version,source_database,snapshot_sha256,data_verified,verified_at)
SELECT 1,1,'sfjzcms_dev',digest,true,clock_timestamp() FROM pg_temp.sfjz_patch_evidence
ON CONFLICT (id) DO NOTHING;

\elif :sfjz_b2
DO $$
BEGIN
    IF (SELECT count(*) FROM sys_menu WHERE menu_type='M' AND parent_id=0 AND path='system' AND del_flag='0')<>1
       OR EXISTS (SELECT 1 FROM sys_menu WHERE del_flag='0' AND perms LIKE 'system:pageStyleSetting:%'
          GROUP BY perms HAVING count(*)>1) THEN
        RAISE EXCEPTION '系统管理根菜单或页面样式权限存在冲突';
    END IF;
    IF (SELECT count(*) FROM sys_menu WHERE del_flag='0' AND
          perms IN ('system:pageStyleSetting:view','system:pageStyleSetting:edit','system:pageStyleSetting:reset')) < 3
       AND (SELECT last_value + is_called::integer FROM public.sys_menu_menu_id_seq) <=
           (SELECT coalesce(max(menu_id),0) FROM sys_menu) THEN
        RAISE EXCEPTION '菜单序列落后于已有 ID，请先核验序列';
    END IF;
END $$;

-- 复用页面样式升级脚本的菜单定义，由本库原生序列取号。
DO $$
DECLARE
    v_system_menu_id bigint;
    v_page_menu_id bigint;
    v_next_id bigint;
BEGIN
    LOCK TABLE public.sys_menu IN SHARE ROW EXCLUSIVE MODE;

    SELECT menu_id INTO v_system_menu_id
    FROM public.sys_menu
    WHERE menu_type = 'M' AND parent_id = 0 AND path = 'system' AND del_flag = '0'
    ORDER BY menu_id LIMIT 1;

    IF v_system_menu_id IS NULL THEN
        RAISE EXCEPTION '系统管理根菜单不存在';
    END IF;

    SELECT menu_id INTO v_page_menu_id
    FROM public.sys_menu
    WHERE perms = 'system:pageStyleSetting:view' AND del_flag = '0'
    ORDER BY menu_id LIMIT 1;

    IF v_page_menu_id IS NULL THEN
        SELECT nextval(pg_get_serial_sequence('public.sys_menu','menu_id')) INTO v_next_id;
        INSERT INTO public.sys_menu (
            menu_id, menu_name, parent_id, order_num, path, component, query, route_name,
            is_frame, is_cache, menu_type, visible, status, del_flag, perms, icon,
            create_by, create_time, remark
        ) VALUES (
            v_next_id, '页面样式设置', v_system_menu_id, 12, 'page-style-setting',
            'system/PageStyleSetting/index', '', 'PageStyleSetting',
            1, 0, 'C', '0', '0', '0', 'system:pageStyleSetting:view', 'setting',
            'admin', CURRENT_TIMESTAMP(0), '页面样式设置'
        );
        v_page_menu_id := v_next_id;
    END IF;

    IF NOT EXISTS (SELECT 1 FROM public.sys_menu WHERE perms = 'system:pageStyleSetting:edit' AND del_flag = '0') THEN
        SELECT nextval(pg_get_serial_sequence('public.sys_menu','menu_id')) INTO v_next_id;
        INSERT INTO public.sys_menu (
            menu_id, menu_name, parent_id, order_num, path, component, query, route_name,
            is_frame, is_cache, menu_type, visible, status, del_flag, perms, icon,
            create_by, create_time, remark
        ) VALUES (
            v_next_id, '页面样式设置修改', v_page_menu_id, 1, '#', '', '', '',
            1, 0, 'F', '0', '0', '0', 'system:pageStyleSetting:edit', '#',
            'admin', CURRENT_TIMESTAMP(0), '页面样式设置'
        );
    END IF;

    IF NOT EXISTS (SELECT 1 FROM public.sys_menu WHERE perms = 'system:pageStyleSetting:reset' AND del_flag = '0') THEN
        SELECT nextval(pg_get_serial_sequence('public.sys_menu','menu_id')) INTO v_next_id;
        INSERT INTO public.sys_menu (
            menu_id, menu_name, parent_id, order_num, path, component, query, route_name,
            is_frame, is_cache, menu_type, visible, status, del_flag, perms, icon,
            create_by, create_time, remark
        ) VALUES (
            v_next_id, '页面样式设置恢复默认', v_page_menu_id, 2, '#', '', '', '',
            1, 0, 'F', '0', '0', '0', 'system:pageStyleSetting:reset', '#',
            'admin', CURRENT_TIMESTAMP(0), '页面样式设置'
        );
    END IF;
END $$;

-- 先补模板，再统一显示名。已有的管理员模板仍按原脚本规则定向替换。
INSERT INTO sys_mail_template
    (mail_type, subject_template, body_template, card_fields, cta_text,
     default_subject, default_body, default_card_fields, default_cta,
     version, create_by, update_by, del_flag)
VALUES
    (15, '[通知] RCA {{业务单号}} 纠正措施已完成',
     E'{{收件人}}，您好：\n{{事项摘要}}', '[0,1]', '在 CMS 查看',
     '[通知] RCA {{业务单号}} 纠正措施已完成',
     E'{{收件人}}，您好：\n{{事项摘要}}', '[0,1]', '在 CMS 查看',
     1, 'system', 'system', '0')
ON CONFLICT (mail_type, del_flag) DO NOTHING;

-- 字段名称映射与现有表单占位提示同步逻辑。
CREATE TEMP TABLE field_display_name_targets(table_name text, column_key text, label text,
    PRIMARY KEY(table_name, column_key)) ON COMMIT DROP;
INSERT INTO field_display_name_targets VALUES
    ('system-user', 'userName', '登录账号'),
    ('system-user', 'nickName', '用户姓名'),
    ('system-user', 'phonenumber', '联系电话'),
    ('system-user', 'activeFlag', '激活状态'),
    ('system-role-auth-user', 'userName', '登录账号'),
    ('system-role-auth-user', 'nickName', '用户姓名'),
    ('system-role-auth-user', 'phonenumber', '联系电话'),
    ('system-role-auth-user', 'activeFlag', '激活状态'),
    ('basic-work-area-staff', 'workArea', '工区'),
    ('basic-witness-template', 'workAreaValue', '工区'),
    ('basic-witness-template', 'componentName', '部件名称'),
    ('basic-witness-template', 'planProcessValue', '工序名称'),
    ('basic-witness-template', 'matchOffset', '匹配修正天数'),
    ('basic-supervision-agreement', 'projectName', '项目名称'),
    ('plan-nuclear-quality-plan', 'projectName', '项目名称'),
    ('plan-witness-notice', 'componentName', '部件名称'),
    ('plan-witness-notice', 'supplierName', '供方名称'),
    ('plan-witness-notice', 'jobNo', '项目工号'),
    ('plan-witness-notice', 'projectName', '项目名称'),
    ('plan-witness-notice', 'planBasis', '计划依据类型'),
    ('plan-witness-notice', 'planProcess', '工序名称'),
    ('plan-witness-notice', 'noticeDate', '提前通知日期'),
    ('plan-witness-notice', 'workArea', '工区'),
    ('plan-internal-witness-plan', 'jobNo', '项目工号'),
    ('plan-internal-witness-plan', 'projectName', '项目名称'),
    ('plan-internal-witness-plan', 'planBasis', '计划依据类型'),
    ('plan-internal-witness-plan', 'componentName', '部件名称'),
    ('plan-internal-witness-plan', 'planProcessValue', '工序名称'),
    ('plan-internal-witness-plan', 'noticeDate', '提前通知日期'),
    ('plan-internal-witness-plan', 'workAreaValue', '工区'),
    ('plan-internal-witness-plan', 'planFinishDate', '计划完工日期'),
    ('plan-supplier-witness-plan', 'jobNo', '项目工号'),
    ('plan-supplier-witness-plan', 'projectName', '项目名称'),
    ('plan-supplier-witness-plan', 'planBasis', '计划依据类型'),
    ('plan-supplier-witness-plan', 'componentName', '部件名称'),
    ('plan-supplier-witness-plan', 'planProcess', '工序名称'),
    ('plan-supplier-witness-plan', 'noticeDate', '提前通知日期'),
    ('plan-supplier-witness-plan', 'supplierName', '供方名称'),
    ('plan-supplier-witness-plan', 'supervisionUnit', '监理单位'),
    ('plan-supplier-witness-plan', 'supervisionRepresentative', '监理方代表'),
    ('plan-supplier-witness-plan', 'supervisionPhone', '监理联系电话'),
    ('plan-supplier-witness-plan', 'purchaseOwnerName', '采购条线负责人'),
    ('plan-supplier-witness-plan', 'productStorageDate', '产品入库日期'),
    ('plan-supplier-witness-plan', 'mqcpFlag', '是否已上MQCP平台'),
    ('plan-component-plan-detail', 'jobNo', '项目工号'),
    ('plan-component-plan-detail', 'componentName', '部件名称'),
    ('plan-component-plan-detail', 'processName', '工序名称'),
    ('plan-component-plan-detail', 'workArea', '工区'),
    ('plan-rca', 'reportNo', 'RCA编号'),
    ('plan-rca', 'projectName', '项目名称'),
    ('plan-rca', 'issueCategory', '问题归类'),
    ('plan-rca', 'issueLevel', '问题等级'),
    ('plan-rca', 'componentName', '部件名称'),
    ('plan-rca', 'jobNo', '项目工号'),
    ('plan-rca', 'processName', '工序名称'),
    ('plan-quality-monitor-release', 'projectName', '项目名称'),
    ('work-contact-internal-contact', 'jobNo', '项目工号'),
    ('work-contact-internal-contact', 'projectName', '项目名称'),
    ('system-workflow-task-todo', 'jobNo', '项目工号'),
    ('system-workflow-task-todo', 'projectName', '项目名称'),
    ('system-workflow-task-due-soon', 'jobNo', '项目工号'),
    ('system-workflow-task-due-soon', 'projectName', '项目名称'),
    ('system-workflow-task-notice', 'projectName', '项目名称'),
    ('system-workflow-task-notice', 'jobNo', '项目工号'),
    ('system-workflow-task-done', 'jobNo', '项目工号'),
    ('system-workflow-task-done', 'projectName', '项目名称'),
    ('knowledge-base-document-archive', 'jobNo', '项目工号'),
    ('knowledge-base-document-archive', 'projectName', '项目名称'),
    ('knowledge-base-document-archive', 'componentName', '部件名称'),
    ('system-auth-audit', 'nickName', '用户姓名'),
    ('system-auth-audit', 'userName', '登录账号'),
    ('overlay-nuclear-witness-candidates', 'componentName', '部件名称'),
    ('overlay-nuclear-witness-candidates', 'planProcessValue', '工序名称'),
    ('overlay-nuclear-witness-preview', 'componentName', '部件名称'),
    ('overlay-nuclear-witness-preview', 'planProcessValue', '工序名称'),
    ('overlay-agreement-witness-candidates', 'workAreaValue', '工区'),
    ('overlay-agreement-witness-candidates', 'componentName', '部件名称'),
    ('overlay-agreement-witness-candidates', 'planProcessValue', '工序名称'),
    ('overlay-agreement-witness-candidates', 'matchOffset', '匹配修正天数'),
    ('overlay-agreement-witness-candidates', 'planFinishDate', '计划完工日期'),
    ('overlay-archive-candidates', 'jobNo', '项目工号'),
    ('overlay-archive-candidates', 'projectName', '项目名称'),
    ('overlay-archive-candidates', 'componentName', '部件名称'),
    ('overlay-statistics-contacts', 'jobNo', '项目工号'),
    ('overlay-statistics-contacts', 'projectName', '项目名称'),
    ('overlay-statistics-witness', 'jobNo', '项目工号'),
    ('overlay-statistics-witness', 'projectName', '项目名称'),
    ('overlay-statistics-witness', 'componentName', '部件名称'),
    ('overlay-statistics-date-issues', 'jobNo', '项目工号'),
    ('overlay-statistics-date-issues', 'projectName', '项目名称'),
    ('overlay-statistics-date-issues', 'componentName', '部件名称'),
    ('overlay-statistics-rca', 'reportNo', 'RCA编号'),
    ('overlay-statistics-rca', 'jobNo', '项目工号'),
    ('overlay-statistics-rca', 'projectName', '项目名称'),
    ('overlay-statistics-rca', 'componentName', '部件名称'),
    ('overlay-statistics-rca', 'issueCategory', '问题归类'),
    ('overlay-statistics-units', 'jobNo', '项目工号'),
    ('overlay-statistics-units', 'projectName', '项目名称'),
    ('overlay-statistics-units', 'planFinishDate', '计划完工日期'),
    ('overlay-dispatch-witness-candidates', 'workAreaValue', '工区'),
    ('overlay-dispatch-witness-candidates', 'componentName', '部件名称'),
    ('overlay-dispatch-witness-candidates', 'planProcessValue', '工序名称'),
    ('overlay-dispatch-witness-candidates', 'matchOffset', '匹配修正天数'),
    ('overlay-dispatch-witness-candidates', 'planFinishDate', '计划完工日期'),
    ('overlay-dispatch-witness-preview', 'planProcessValue', '工序名称'),
    ('overlay-dispatch-witness-preview', 'planFinishDate', '计划完工日期'),
    ('overlay-dispatch-witness-preview', 'matchOffset', '匹配修正天数'),
    ('overlay-back-template-preview', 'workAreaValue', '工区'),
    ('overlay-back-template-preview', 'componentName', '部件名称'),
    ('overlay-back-template-preview', 'planProcessValue', '工序名称'),
    ('overlay-back-template-preview', 'matchOffset', '匹配修正天数'),
    ('overlay-witness-notice-candidates', 'jobNo', '项目工号'),
    ('overlay-witness-notice-candidates', 'projectName', '项目名称'),
    ('overlay-witness-notice-candidates', 'componentName', '部件名称'),
    ('overlay-witness-notice-candidates', 'planProcessName', '工序名称'),
    ('overlay-role-user-selector', 'userName', '登录账号'),
    ('overlay-role-user-selector', 'nickName', '用户姓名'),
    ('overlay-role-user-selector', 'phonenumber', '联系电话'),
    ('knowledge-base-documents', 'jobNo', '项目工号'),
    ('knowledge-base-documents', 'componentName', '部件名称'),
    ('knowledge-base-documents', 'workArea', '工区'),
    ('plan-production-schedule-detail', 'jobNo', '项目工号'),
    ('plan-production-schedule-detail', 'productionLine', '部件名称'),
    ('plan-production-schedule-detail', 'processName', '工序名称'),
    ('plan-production-schedule-detail', 'planFinishDate', '计划完工日期'),
    ('plan-production-schedule-detail', 'workArea', '工区');

-- 表单配置没有独立显示名称列；仅同步其中已经存在的旧占位提示。
CREATE TEMP TABLE field_display_name_forms ON COMMIT DROP AS
SELECT f.id, f.table_name, f.column_key, f.add_props_json, f.edit_props_json,
    CASE WHEN f.add_props_json->>'placeholder' ~ '(工号|员工名|昵称|手机号|手机号码|作业计划工序|请输入工序$|请选择工序$|请输入部件$|请选择部件$|请输入项目$|请选择项目$)'
         THEN jsonb_set(f.add_props_json, '{placeholder}', to_jsonb(
              CASE WHEN f.add_props_json->>'placeholder' LIKE '请选择%' THEN '请选择' ELSE '请输入' END || t.label))
         ELSE f.add_props_json END AS after_add,
    CASE WHEN f.edit_props_json->>'placeholder' ~ '(工号|员工名|昵称|手机号|手机号码|作业计划工序|请输入工序$|请选择工序$|请输入部件$|请选择部件$|请输入项目$|请选择项目$)'
         THEN jsonb_set(f.edit_props_json, '{placeholder}', to_jsonb(
              CASE WHEN f.edit_props_json->>'placeholder' LIKE '请选择%' THEN '请选择' ELSE '请输入' END || t.label))
         ELSE f.edit_props_json END AS after_edit
FROM sys_table_form_field_default f JOIN field_display_name_targets t USING(table_name, column_key);
UPDATE sys_table_column_default c SET display_name = t.label
FROM field_display_name_targets t WHERE c.table_name = t.table_name AND c.column_key = t.column_key
  AND c.display_name IS DISTINCT FROM t.label;
UPDATE sys_table_form_field_default f SET add_props_json = t.after_add, edit_props_json = t.after_edit
FROM field_display_name_forms t WHERE f.id = t.id
  AND (f.add_props_json, f.edit_props_json) IS DISTINCT FROM (t.after_add, t.after_edit);

-- 同步当前有效配置，保留历史配置及取号进度。
-- 与取号使用同一规则行锁；不覆盖 current_seq/current_period，避免并发取号丢失。
SELECT rule_id FROM sys_form_code WHERE form_type = 3 AND del_flag = '0' FOR UPDATE;

CREATE TEMP TABLE rca_code_before ON COMMIT DROP AS
SELECT rule_id, rule_code, seq_length, reset_cycle, start_seq, current_seq,
       current_period, legacy_enabled, legacy_template, status, del_flag
FROM sys_form_code WHERE form_type = 3 AND del_flag = '0';

-- 仅转换指定配置字段中的业务名称，保留 RCA_CODE、规则编码和 RCA-GEN-001 等旧单号。
CREATE OR REPLACE FUNCTION pg_temp.rca_display_name(source text)
RETURNS text LANGUAGE sql IMMUTABLE STRICT AS $$
    SELECT regexp_replace(
        regexp_replace(source COLLATE "C", '(?<![A-Za-z0-9_.])RCA[[:space:]]*报告', '意见整改单', 'g'),
        '(?<![A-Za-z0-9_.])RCA(?![A-Za-z0-9_.-])', '意见整改单', 'g');
$$;

UPDATE sys_menu SET menu_name = pg_temp.rca_display_name(menu_name)
WHERE del_flag='0' AND (perms LIKE 'planManagement:rca:%' OR component = 'planManagement/rca/index')
  AND menu_name IS DISTINCT FROM pg_temp.rca_display_name(menu_name);

UPDATE sys_form_code
SET rule_name = '意见整改单编号', prefix = 'YJZGD',
    template = CASE WHEN template COLLATE "C" ~ '^RCA(?![A-Za-z0-9_])'
                    THEN regexp_replace(template COLLATE "C", '^RCA', '{PREFIX}') ELSE template END
WHERE form_type = 3 AND del_flag = '0'
  AND (rule_name IS DISTINCT FROM '意见整改单编号' OR prefix IS DISTINCT FROM 'YJZGD'
       OR template COLLATE "C" ~ '^RCA(?![A-Za-z0-9_])');

UPDATE sf_dict_data d SET dict_label = '意见整改单案例'
FROM sf_dict_type t
WHERE d.dict_id = t.dict_id AND t.dict_type = 'knowledge_document_type'
  AND t.del_flag='0' AND d.del_flag='0' AND d.dict_value = '0' AND d.dict_label IS DISTINCT FROM '意见整改单案例';

UPDATE sys_workflow_config SET flow_name = pg_temp.rca_display_name(flow_name)
WHERE form_key = 3 AND del_flag='0' AND flow_name IS DISTINCT FROM pg_temp.rca_display_name(flow_name);

-- 系统列显示名优先于代码默认标题；保留管理员设置的列宽、顺序及用户个人偏好。
UPDATE sys_table_column_default SET display_name = pg_temp.rca_display_name(display_name)
WHERE ((table_name IN ('plan-rca', 'overlay-statistics-rca') AND column_key = 'reportNo')
       OR (table_name IN ('knowledge-base-documents', 'knowledge-base-document-archive')
           AND column_key IN ('rcaNo', 'rcaStatus')))
  AND display_name IS DISTINCT FROM pg_temp.rca_display_name(display_name);

UPDATE sys_notification_rule SET rule_name = pg_temp.rca_display_name(rule_name)
WHERE rule_code IN ('RCA_ANALYSIS_FILL_TIMEOUT', 'RCA_MEASURE_FILL_TIMEOUT')
  AND rule_name IS DISTINCT FROM pg_temp.rca_display_name(rule_name);

-- 模板包含管理员自定义内容：只换固定业务词，不重置模板、不变更历史投递或待发邮件。
UPDATE sys_mail_template
SET subject_template = pg_temp.rca_display_name(subject_template),
    body_template = pg_temp.rca_display_name(body_template),
    default_subject = pg_temp.rca_display_name(default_subject),
    default_body = pg_temp.rca_display_name(default_body)
WHERE del_flag='0' AND mail_type IN (2, 14, 15)
  AND (subject_template IS DISTINCT FROM pg_temp.rca_display_name(subject_template)
       OR body_template IS DISTINCT FROM pg_temp.rca_display_name(body_template)
       OR default_subject IS DISTINCT FROM pg_temp.rca_display_name(default_subject)
       OR default_body IS DISTINCT FROM pg_temp.rca_display_name(default_body));

DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM rca_code_before b JOIN sys_form_code c USING (rule_id)
        WHERE ROW(b.rule_code, b.seq_length, b.reset_cycle, b.start_seq, b.current_seq,
                  b.current_period, b.legacy_enabled, b.legacy_template, b.status, b.del_flag)
           IS DISTINCT FROM
              ROW(c.rule_code, c.seq_length, c.reset_cycle, c.start_seq, c.current_seq,
                  c.current_period, c.legacy_enabled, c.legacy_template, c.status, c.del_flag)
    ) THEN
        RAISE EXCEPTION '编码规则的计数、周期或兼容配置发生意外变化';
    END IF;
    IF EXISTS (
        SELECT 1 FROM sys_form_code WHERE form_type = 3 AND del_flag = '0'
          AND (prefix IS DISTINCT FROM 'YJZGD' OR rule_name <> '意见整改单编号'
               OR (template NOT LIKE '{PREFIX}%' AND template NOT LIKE 'YJZGD%'))
    ) THEN
        RAISE EXCEPTION '意见整改单编码规则未使用开头前缀，请核对自定义模板';
    END IF;
END $$;

\elif :sfjz_b3
UPDATE sf_dispatch_plan p
SET imported_flag=1
WHERE p.imported_flag=0 AND EXISTS (
    SELECT 1 FROM sf_dispatch_import_log l WHERE l.plan_id=p.plan_id AND l.import_status='0'
);
UPDATE sf_component_plan SET imported_flag=1
WHERE imported_flag=0 AND nullif(trim(source_file_name),'') IS NOT NULL;

WITH expected AS (
    SELECT a.agreement_id,
           CASE WHEN btrim(a.factory_job_no_capacity)<>'' AND (
               EXISTS (SELECT 1 FROM sf_dispatch_plan_detail d JOIN sf_dispatch_plan p
                       ON p.plan_id=d.plan_id AND p.del_flag='0'
                       WHERE d.del_flag='0' AND btrim(d.job_no)=btrim(a.factory_job_no_capacity))
               OR EXISTS (SELECT 1 FROM sf_internal_witness_plan w
                          WHERE w.del_flag='0' AND btrim(w.job_no)=btrim(a.factory_job_no_capacity))
           ) THEN '2' ELSE '0' END AS new_status
    FROM sf_supervision_agreement a WHERE a.del_flag='0'
)
UPDATE sf_supervision_agreement a SET decompose_status=e.new_status
FROM expected e WHERE a.agreement_id=e.agreement_id AND a.decompose_status IS DISTINCT FROM e.new_status;

UPDATE sf_witness_notice n SET stage=5, progress=100
FROM sys_workflow_instance i
WHERE n.del_flag='0' AND i.instance_id=n.workflow_instance_id AND i.del_flag='0'
  AND i.form_key=4 AND i.business_id=n.notice_id AND i.instance_status=1
  AND (n.stage IS DISTINCT FROM 5 OR n.progress IS DISTINCT FROM 100);
UPDATE sf_witness_notice SET progress=stage * 20
WHERE del_flag='0' AND stage BETWEEN 0 AND 4 AND progress IS DISTINCT FROM stage * 20;

\elif :sfjz_b4
\if :{?legacy_compat_ref}
\else
\set legacy_compat_ref ''
\endif
SELECT length(btrim(:'legacy_compat_ref')) > 0 AS sfjz_compat_checked \gset
\if :sfjz_compat_checked
\else
DO $$ BEGIN RAISE EXCEPTION '需提供两类旧实例在当前应用下的隔离演练记录编号'; END $$;
\endif

DO $$
BEGIN
    IF EXISTS (SELECT form_key FROM (VALUES (2),(3)) forms(form_key)
               WHERE (SELECT count(*) FROM sys_workflow_config c WHERE c.form_key=forms.form_key AND c.del_flag='0') <> 1) THEN
        RAISE EXCEPTION 'RCA 或质量放行当前流程配置数量与预检不符';
    END IF;
END $$;

-- 配置一次性写入当前数值策略契约，由应用服务发布新的冻结快照。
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
        THEN left(version, 24) || '-split10' ELSE version END,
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

-- 只改质量放行当前配置的指定名称。旧配置快照、任务和日志保留。
WITH config AS (
    SELECT config_id, config_json::jsonb AS doc FROM sys_workflow_config WHERE form_key=2 AND del_flag='0'
), renamed AS (
    SELECT config_id, jsonb_set(jsonb_set(doc,'{nodes}',
        (SELECT jsonb_agg(CASE WHEN item->>'nodeCode'='EXTERNAL_INSPECTION' AND item->>'name'='外检执行'
            THEN item || '{"name":"质量放行"}'::jsonb ELSE item END ORDER BY ord)
         FROM jsonb_array_elements(doc->'nodes') WITH ORDINALITY AS n(item,ord))),
        '{sections}',
        (SELECT jsonb_agg(CASE WHEN item->>'key'='external_files' AND item->>'name'='外检执行'
            THEN item || '{"name":"质量放行"}'::jsonb ELSE item END ORDER BY ord)
         FROM jsonb_array_elements(doc->'sections') WITH ORDINALITY AS s(item,ord))) AS doc
    FROM config
)
UPDATE sys_workflow_config c SET config_json=r.doc::text, config_fingerprint=NULL
FROM renamed r WHERE c.config_id=r.config_id AND c.config_json::jsonb IS DISTINCT FROM r.doc;

-- 沿用 RCA 原节点迁移口径，仅准备新版配置。旧实例和旧发布快照由应用继续读取。
WITH current_config AS (
    SELECT config_id, config_json::jsonb AS doc FROM sys_workflow_config WHERE form_key=3 AND del_flag='0'
), modified AS (
    SELECT config_id, jsonb_set(jsonb_set(doc,'{sections}',coalesce(
        (SELECT jsonb_agg(item ORDER BY ord) FROM jsonb_array_elements(doc->'sections') WITH ORDINALITY s(item,ord)
         WHERE item->>'key'<>'cause_review'),'[]'::jsonb)),'{nodes}',coalesce(
        (SELECT jsonb_agg(
             CASE WHEN item#>>'{rollbackRule,targetNodeCode}'='CAUSE_REVIEW'
                  THEN jsonb_set(item,'{rollbackRule,targetNodeCode}','"ANALYSIS"') ELSE item END
             || CASE WHEN item->>'nodeCode'='ANALYSIS'
                  THEN '{"submitButtonText":"提交至责任判定与纠正措施"}'::jsonb ELSE '{}'::jsonb END ORDER BY ord)
         FROM jsonb_array_elements(doc->'nodes') WITH ORDINALITY n(item,ord)
         WHERE item->>'nodeCode'<>'CAUSE_REVIEW'),'[]'::jsonb)) AS doc
    FROM current_config
)
UPDATE sys_workflow_config c
SET config_json=m.doc::text, config_fingerprint=NULL, version=left(c.version,23)||'-rca-no5',
    update_by='admin', update_time=localtimestamp
FROM modified m WHERE c.config_id=m.config_id AND c.config_json::jsonb IS DISTINCT FROM m.doc;

DO $$
BEGIN
    IF (SELECT jsonb_agg(n.item->>'nodeCode' ORDER BY n.ord) FROM sys_workflow_config c
        CROSS JOIN LATERAL jsonb_array_elements(c.config_json::jsonb->'nodes') WITH ORDINALITY n(item,ord)
        WHERE c.form_key=3 AND c.del_flag='0')
        IS DISTINCT FROM '["PROBLEM","ANALYSIS","DUTY_MEASURE","CLOSE_VERIFY","COMPLETED"]'::jsonb THEN
        RAISE EXCEPTION 'RCA 新版节点顺序不符合现有应用';
    END IF;
    IF EXISTS (SELECT 1 FROM sys_workflow_config c JOIN sys_workflow_config_snapshot s
          ON s.config_id=c.config_id AND s.version=c.version AND s.del_flag='0'
          WHERE c.form_key IN (2,3) AND c.del_flag='0' AND c.config_fingerprint IS NULL) THEN
        RAISE EXCEPTION '待发布流程版本与已有快照冲突';
    END IF;
END $$;
\endif

SELECT pg_temp.sfjz_capture('pg_temp.sfjz_patch_after');

DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM pg_temp.sfjz_patch_before b FULL JOIN pg_temp.sfjz_patch_after a USING(rel,id)
        JOIN pg_temp.sfjz_patch_tables t ON t.rel=coalesce(b.rel,a.rel)
        WHERE a.id IS NULL
           OR (b.id IS NULL AND t.rel NOT IN ('sfjz_migration.state'::regclass,
                                             'public.sys_menu'::regclass,'public.sys_mail_template'::regclass))
           OR (b.id IS NOT NULL AND a.id IS NOT NULL
               AND (b.row_data-t.fields) IS DISTINCT FROM (a.row_data-t.fields))
    ) THEN
        RAISE EXCEPTION 'SQL 产生了未列明的行或字段改动，已回滚';
    END IF;
END $$;

INSERT INTO sfjz_patch_backup(manifest)
SELECT jsonb_build_object(
    'scope',to_jsonb(s),
    'evidence_ref',e.evidence_ref,
    'prechange_backup_sha256',nullif(e.prechange_backup_digest,''),
    'rows',coalesce((SELECT jsonb_agg(jsonb_build_object(
        'table_name', t.rel::text, 'id', a.id, 'inserted', b.id IS NULL,
        'before_values', CASE WHEN b.id IS NOT NULL THEN
            (SELECT coalesce(jsonb_object_agg(f,b.row_data->f),'{}'::jsonb)
             FROM unnest(t.fields) f WHERE b.row_data->f IS DISTINCT FROM a.row_data->f)
            END,
        'after_hash', sha256(convert_to((a.row_data-t.ignored_for_hash)::text,'UTF8'))::text
    ) ORDER BY t.rel::text,a.id)
    FROM pg_temp.sfjz_patch_after a JOIN pg_temp.sfjz_patch_tables t USING(rel)
    LEFT JOIN pg_temp.sfjz_patch_before b USING(rel,id)
    WHERE b.row_data IS DISTINCT FROM a.row_data),'[]'::jsonb),
    'revoke',coalesce((SELECT jsonb_agg(revoke_sql ORDER BY ordinal DESC) FROM pg_temp.sfjz_patch_acl),'[]'::jsonb),
    'role_settings',coalesce((SELECT jsonb_agg(to_jsonb(r) ORDER BY name) FROM pg_temp.sfjz_patch_settings r),'[]'::jsonb)
)
FROM pg_temp.sfjz_patch_scope s CROSS JOIN pg_temp.sfjz_patch_evidence e;

-- 每次执行生成独立回滚清单，避免重跑覆盖最早的回滚依据。
SELECT rtrim(:'rollback_dir','/') || '/sfjzcms_temp-batch-' || batch || '-' ||
       gen_random_uuid()::text || '.undo.sql' AS sfjz_undo_path
FROM pg_temp.sfjz_patch_scope \gset
\pset format unaligned
\pset tuples_only on
SELECT format('INSERT INTO pg_temp.sfjz_patch_backup(manifest) VALUES (%L::jsonb);',manifest::text)
FROM pg_temp.sfjz_patch_backup \g :sfjz_undo_path

SELECT jsonb_build_object('batch',manifest#>>'{scope,batch}','rows',jsonb_array_length(manifest->'rows'),
                         'grants',jsonb_array_length(manifest->'revoke'),
                         'role_settings',jsonb_array_length(manifest->'role_settings'),
                         'rollback_file',:'sfjz_undo_path')
FROM pg_temp.sfjz_patch_backup;
COMMIT;
