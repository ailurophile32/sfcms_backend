-- PostgreSQL：FIELD-001～FIELD-021 显示名称统一，不改业务表、编码或列偏好。
-- 在同一维护连接运行。执行后必须将最后一个 SELECT 返回的备份JSON保存到Git外；
-- 跨连接回滚时，用 set_config('sfjzcms.field_display_names_backup', '<备份JSON>', false) 加载。
-- 重跑沿用原备份，不覆盖首次升级前的值；回滚只恢复本次改动且未被后续修改的属性。
BEGIN;
SET LOCAL lock_timeout = '5s';
LOCK TABLE sys_table_column_default, sys_table_form_field_default IN SHARE ROW EXCLUSIVE MODE;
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

DO $$
DECLARE
    backup jsonb := NULLIF(current_setting('sfjzcms.field_display_names_backup', true), '')::jsonb;
BEGIN
    IF backup IS NULL THEN
        SELECT jsonb_build_object('migration', 'field_display_names_20261030', 'database', current_database(),
            'columns', COALESCE((SELECT jsonb_agg(jsonb_build_object('id', c.id,
                'table_name', c.table_name, 'column_key', c.column_key,
                'before_name', c.display_name, 'after_name', t.label))
                FROM sys_table_column_default c JOIN field_display_name_targets t USING(table_name, column_key)
                WHERE c.display_name IS DISTINCT FROM t.label), '[]'::jsonb),
            'forms', COALESCE((SELECT jsonb_agg(to_jsonb(f)) FROM field_display_name_forms f
                WHERE (f.add_props_json, f.edit_props_json) IS DISTINCT FROM (f.after_add, f.after_edit)), '[]'::jsonb)) INTO backup;
        PERFORM set_config('sfjzcms.field_display_names_backup', backup::text, false);
    ELSIF backup->>'migration' IS DISTINCT FROM 'field_display_names_20261030'
       OR backup->>'database' IS DISTINCT FROM current_database() THEN
        RAISE EXCEPTION '备份属于其他升级或数据库，已停止';
    END IF;
    -- 沿用备份时，拒绝升级后新出现的覆盖，确保每个改动都可精确回滚。
    IF EXISTS (SELECT 1 FROM sys_table_column_default c JOIN field_display_name_targets t USING(table_name, column_key)
        LEFT JOIN jsonb_to_recordset(backup->'columns') AS b(id bigint, before_name text, after_name text) ON b.id = c.id
        WHERE c.display_name IS DISTINCT FROM t.label AND
            (b.id IS NULL OR (c.display_name IS DISTINCT FROM b.before_name AND c.display_name IS DISTINCT FROM b.after_name)))
       OR EXISTS (SELECT 1 FROM field_display_name_forms f
        LEFT JOIN jsonb_to_recordset(backup->'forms') AS b(id bigint, add_props_json jsonb, edit_props_json jsonb,
            after_add jsonb, after_edit jsonb) ON b.id = f.id
        WHERE (f.add_props_json, f.edit_props_json) IS DISTINCT FROM (f.after_add, f.after_edit)
          AND (b.id IS NULL OR ((f.add_props_json, f.edit_props_json) IS DISTINCT FROM (b.add_props_json, b.edit_props_json)
            AND (f.add_props_json, f.edit_props_json) IS DISTINCT FROM (b.after_add, b.after_edit)))) THEN
        RAISE EXCEPTION '配置已在备份后变化，请核对后重新备份';
    END IF;
END $$;
UPDATE sys_table_column_default c SET display_name = t.label
FROM field_display_name_targets t WHERE c.table_name = t.table_name AND c.column_key = t.column_key
  AND c.display_name IS DISTINCT FROM t.label;
UPDATE sys_table_form_field_default f SET add_props_json = t.after_add, edit_props_json = t.after_edit
FROM field_display_name_forms t WHERE f.id = t.id
  AND (f.add_props_json, f.edit_props_json) IS DISTINCT FROM (t.after_add, t.after_edit);
COMMIT;
SELECT current_setting('sfjzcms.field_display_names_backup') AS rollback_backup_json;
