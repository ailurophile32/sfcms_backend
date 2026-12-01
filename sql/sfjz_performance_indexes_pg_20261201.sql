-- PostgreSQL 18+ 数据库性能索引优化正向迁移脚本（方案 B：P0+P1 共 38 条新增索引 + 12 条冗余/失效索引清理）
-- 事务边界：本脚本使用 CREATE/DROP INDEX CONCURRENTLY 在线无锁执行，严禁包裹在显式 BEGIN/COMMIT 事务块中；
--           请使用 psql -v ON_ERROR_STOP=1 在自动提交模式下逐条执行。
-- 幂等说明：全部 CREATE/DROP 均带 IF NOT EXISTS / IF EXISTS；若中途中断留下 indisvalid = false 的索引，
--           请先运行对应 _verify.sql 定位并 DROP INDEX CONCURRENTLY 后重新执行。
-- 安全守卫：先创建全部 38 条新索引，经 DO 块校验全部有效就绪后，才执行 12 条冗余/失效索引清理；
--           严禁删除 SysNotificationMapper.xml 运行时自检的 3 条 sys_workflow_task 索引。

-- ============================================================
-- 1. P0 核心索引（12 条）
-- ============================================================

-- 1.1 sys_dict_data: 补齐按 dict_type 查字典及标签索引（消除全表扫描与排序）
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_sys_dict_data_type_active
    ON public.sys_dict_data (dict_type, status, dict_sort ASC NULLS FIRST, dict_code ASC NULLS FIRST)
    INCLUDE (dict_value, dict_label)
    WHERE del_flag = '0';

-- 1.2 sf_dict_data: 部分索引 + 对齐 ASC NULLS FIRST（排除已逻辑删除行，支持计数 Index-Only Scan 与免排序）
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_sf_dict_data_active_sort
    ON public.sf_dict_data (dict_id, status, dict_sort ASC NULLS FIRST, dict_code ASC NULLS FIRST)
    WHERE del_flag = '0';

-- 1.3 sys_workflow_log: 默认时间倒序分页索引（消除宽表全扫与排序）
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_workflow_log_operate_active
    ON public.sys_workflow_log (operate_time DESC NULLS LAST, log_id DESC NULLS LAST)
    WHERE del_flag = '0';

-- 1.4 sys_auth_audit: 对齐 DESC NULLS LAST 排序方向（修复既有索引失效）
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_auth_audit_occurred_desc
    ON public.sys_auth_audit (occurred_at DESC NULLS LAST, audit_id DESC NULLS LAST);

-- 1.5 sf_witness_point_template: 默认分页排序索引 + 部件前导反查索引
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_sf_wpt_active_list_sort
    ON public.sf_witness_point_template (update_time DESC NULLS LAST, create_time DESC NULLS LAST, template_id DESC NULLS LAST)
    WHERE del_flag = '0';

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_sf_wpt_active_component
    ON public.sf_witness_point_template (component_name, plan_process_value, witness_point_value)
    WHERE del_flag = '0';

-- 1.6 sf_nuclear_quality_plan: 厂内列表有序分页 + 版本链 NOT EXISTS Index-Only Scan（消除 O(N^2) 退化）
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_sf_nqp_scope_active_list
    ON public.sf_nuclear_quality_plan (plan_scope, plan_id DESC NULLS LAST)
    WHERE del_flag = '0';

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_sf_nqp_version_root_active
    ON public.sf_nuclear_quality_plan (plan_scope, version_root_id, plan_id DESC NULLS LAST)
    INCLUDE (status, create_user_id)
    WHERE del_flag = '0' AND version_root_id IS NOT NULL;

-- 1.7 sys_user: 登录/查重/HRP FOR UPDATE 索引（非部分索引，兼容无 del_flag 条件）+ 部门过滤索引
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_sys_user_user_name_del
    ON public.sys_user (user_name, del_flag);

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_sys_user_dept_active
    ON public.sys_user (dept_id)
    WHERE del_flag = '0';

-- 1.8 sys_menu: 父节点子菜单查询 + 权限标识反查（覆盖无 del_flag 的通知子查询与权限查找）
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_sys_menu_parent_active
    ON public.sys_menu (parent_id, order_num)
    WHERE del_flag = '0';

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_sys_menu_perms_menu
    ON public.sys_menu (perms, menu_id)
    INCLUDE (path, component, menu_type, del_flag)
    WHERE perms IS NOT NULL AND perms <> '';

-- ============================================================
-- 2. P1 业务台账、统计看板与工作流扩展索引（26 条）
-- ============================================================

-- 2.1 sf_work_contact_attachment_receipt: 替代失效的 left(file_name, 191) 函数索引
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_sf_wcar_file_name_receipt
    ON public.sf_work_contact_attachment_receipt (file_name, receipt_id DESC NULLS LAST);

-- 2.2 sys_workflow_instance: 默认列表倒序 + 按表单提交时间范围统计
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_workflow_instance_active_list
    ON public.sys_workflow_instance (instance_id DESC NULLS LAST)
    WHERE del_flag = '0';

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_workflow_instance_form_create_active
    ON public.sys_workflow_instance (form_key, create_time, business_id)
    WHERE del_flag = '0';

-- 2.3 sys_workflow_config / sys_workflow_config_snapshot: 补齐新链路 form_key 索引
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_workflow_config_form_key_active
    ON public.sys_workflow_config (form_key, status)
    WHERE del_flag = '0';

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_workflow_snapshot_form_key_active
    ON public.sys_workflow_config_snapshot (form_key, snapshot_id DESC NULLS LAST)
    WHERE del_flag = '0';

-- 2.4 sys_workflow_task: 轻量化待办/已办排序对齐部分索引
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_workflow_task_user_pending_desc
    ON public.sys_workflow_task (assignee_user_id, record_type, notify_time DESC NULLS LAST, task_id DESC NULLS LAST)
    WHERE del_flag = '0' AND task_status = 0;

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_workflow_task_user_done_active
    ON public.sys_workflow_task (assignee_user_id, record_type, task_status, operate_time DESC NULLS LAST, task_id DESC NULLS LAST)
    WHERE del_flag = '0';

-- 2.5 sf_internal_witness_plan: 列表默认倒序、创建人过滤、按来源明细反查
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_sf_iwp_active_list_desc
    ON public.sf_internal_witness_plan (plan_id DESC NULLS LAST)
    WHERE del_flag = '0';

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_sf_iwp_active_creator_desc
    ON public.sf_internal_witness_plan (create_user_id, plan_id DESC NULLS LAST)
    WHERE del_flag = '0';

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_sf_iwp_source_detail_active
    ON public.sf_internal_witness_plan (source_type, source_detail_id)
    WHERE del_flag = '0' AND source_detail_id IS NOT NULL;

-- 2.6 sf_witness_notice: 分类列表倒序 + 按厂内计划取最新通知（免排序/免回表）
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_sf_wn_active_category_desc
    ON public.sf_witness_notice (category_type, notice_id DESC NULLS LAST)
    WHERE del_flag = '0';

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_sf_wn_internal_active_desc
    ON public.sf_witness_notice (internal_plan_id, notice_id DESC NULLS LAST)
    INCLUDE (status, witness_status, is_over_point)
    WHERE del_flag = '0' AND internal_plan_id IS NOT NULL;

-- 2.7 sf_dispatch_plan_detail / sf_component_plan_detail: 在制机组统计日期区间 + 明细默认排序
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_sf_dpd_active_dates
    ON public.sf_dispatch_plan_detail (plan_start_date, plan_finish_date)
    INCLUDE (plan_id, job_no)
    WHERE del_flag = '0' AND job_no <> '';

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_sf_dpd_plan_active_sort
    ON public.sf_dispatch_plan_detail (plan_id, plan_start_date ASC NULLS LAST, plan_finish_date ASC NULLS LAST, detail_id ASC NULLS FIRST)
    WHERE del_flag = '0';

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_sf_cpd_plan_active_sort
    ON public.sf_component_plan_detail (plan_id, start_date ASC NULLS FIRST, finish_date ASC NULLS FIRST, detail_id ASC NULLS FIRST)
    WHERE del_flag = '0';

-- 2.8 其余业务台账默认分页与关联索引
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_sf_qmr_active_list_desc
    ON public.sf_quality_monitor_release (release_id DESC NULLS LAST)
    WHERE del_flag = '0';

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_sf_rca_active_list_desc
    ON public.sf_rca_report (report_id DESC NULLS LAST)
    WHERE del_flag = '0';

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_sf_rca_work_contact_active
    ON public.sf_rca_report (work_contact_id, report_id DESC NULLS LAST)
    INCLUDE (report_no)
    WHERE del_flag = '0' AND work_contact_id IS NOT NULL;

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_sf_wc_scope_active_desc
    ON public.sf_work_contact (contact_scope, contact_id DESC NULLS LAST)
    WHERE del_flag = '0';

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_sf_wc_creator_active
    ON public.sf_work_contact (create_user_id, contact_id DESC NULLS LAST)
    WHERE del_flag = '0';

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_sf_dqt_active_list_desc
    ON public.sf_dqt_upload_record (upload_id DESC NULLS LAST)
    WHERE del_flag = '0';

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_sf_kb_doc_hot_active
    ON public.sf_kb_document (view_count DESC NULLS LAST, update_time DESC NULLS LAST, document_id DESC NULLS LAST)
    WHERE del_flag = '0';

-- 2.9 sys_business_notification: 增量变更扫描 + 按规则状态批量关闭
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_sys_bn_update_time
    ON public.sys_business_notification (update_time DESC NULLS LAST);

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_sys_bn_rule_status_biz
    ON public.sys_business_notification (rule_code, notification_status, business_id);

-- 2.10 权限关系表反向索引
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_sys_user_role_role_user
    ON public.sys_user_role (role_id, user_id);

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_sys_role_menu_menu_role
    ON public.sys_role_menu (menu_id, role_id);

-- ============================================================
-- 3. 删旧前安全守卫：确认 38 条新索引全部有效且就绪，否则中止后续清理
-- ============================================================
DO $$
DECLARE
    expected_indexes text[] := ARRAY[
        'idx_sys_dict_data_type_active',
        'idx_sf_dict_data_active_sort',
        'idx_workflow_log_operate_active',
        'idx_auth_audit_occurred_desc',
        'idx_sf_wpt_active_list_sort',
        'idx_sf_wpt_active_component',
        'idx_sf_nqp_scope_active_list',
        'idx_sf_nqp_version_root_active',
        'idx_sys_user_user_name_del',
        'idx_sys_user_dept_active',
        'idx_sys_menu_parent_active',
        'idx_sys_menu_perms_menu',
        'idx_sf_wcar_file_name_receipt',
        'idx_workflow_instance_active_list',
        'idx_workflow_instance_form_create_active',
        'idx_workflow_config_form_key_active',
        'idx_workflow_snapshot_form_key_active',
        'idx_workflow_task_user_pending_desc',
        'idx_workflow_task_user_done_active',
        'idx_sf_iwp_active_list_desc',
        'idx_sf_iwp_active_creator_desc',
        'idx_sf_iwp_source_detail_active',
        'idx_sf_wn_active_category_desc',
        'idx_sf_wn_internal_active_desc',
        'idx_sf_dpd_active_dates',
        'idx_sf_dpd_plan_active_sort',
        'idx_sf_cpd_plan_active_sort',
        'idx_sf_qmr_active_list_desc',
        'idx_sf_rca_active_list_desc',
        'idx_sf_rca_work_contact_active',
        'idx_sf_wc_scope_active_desc',
        'idx_sf_wc_creator_active',
        'idx_sf_dqt_active_list_desc',
        'idx_sf_kb_doc_hot_active',
        'idx_sys_bn_update_time',
        'idx_sys_bn_rule_status_biz',
        'idx_sys_user_role_role_user',
        'idx_sys_role_menu_menu_role'
    ];
    missing_or_invalid text;
BEGIN
    SELECT string_agg(e.idx_name, ', ' ORDER BY e.idx_name)
    INTO missing_or_invalid
    FROM unnest(expected_indexes) AS e(idx_name)
    LEFT JOIN pg_class c ON c.relname = e.idx_name AND c.relkind = 'i'
    LEFT JOIN pg_namespace n ON n.oid = c.relnamespace AND n.nspname = 'public'
    LEFT JOIN pg_index i ON i.indexrelid = c.oid
    WHERE n.oid IS NULL OR NOT COALESCE(i.indisvalid, false) OR NOT COALESCE(i.indisready, false);

    IF missing_or_invalid IS NOT NULL THEN
        RAISE EXCEPTION '新索引缺失或未处于有效就绪状态，已中止后续旧索引清理: %', missing_or_invalid;
    END IF;
END $$;

-- ============================================================
-- 4. 清理 12 条已确认冗余、失效或历史重叠零扫描索引
-- ============================================================
DROP INDEX CONCURRENTLY IF EXISTS public.idx_sf_witness_notice_internal_plan;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_user_table_column_preference;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_sf_dict_type_type_status_menu;

DROP INDEX CONCURRENTLY IF EXISTS public.idx_work_contact_attachment_receipt_file;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_auth_audit_time;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_auth_audit_user_time;

DROP INDEX CONCURRENTLY IF EXISTS public.idx_sys_workflow_task_assignee;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_workflow_task_notice;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_workflow_task_notify_due;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_workflow_task_summary_due;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_workflow_task_summary_form_notify;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_workflow_task_summary_form_done;

-- ============================================================
-- 5. 刷新全部受影响表统计信息
-- ============================================================
ANALYZE public.sys_dict_data,
        public.sf_dict_data,
        public.sf_dict_type,
        public.sys_workflow_log,
        public.sys_auth_audit,
        public.sf_witness_point_template,
        public.sf_nuclear_quality_plan,
        public.sys_user,
        public.sys_menu,
        public.sf_work_contact_attachment_receipt,
        public.sys_workflow_instance,
        public.sys_workflow_config,
        public.sys_workflow_config_snapshot,
        public.sys_workflow_task,
        public.sf_internal_witness_plan,
        public.sf_witness_notice,
        public.sf_dispatch_plan_detail,
        public.sf_component_plan_detail,
        public.sf_quality_monitor_release,
        public.sf_rca_report,
        public.sf_work_contact,
        public.sf_dqt_upload_record,
        public.sf_kb_document,
        public.sys_business_notification,
        public.sys_user_role,
        public.sys_role_menu,
        public.sys_user_table_column_preference;
