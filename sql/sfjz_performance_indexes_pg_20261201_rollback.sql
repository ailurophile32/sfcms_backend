-- PostgreSQL 18+ 数据库性能索引优化回滚脚本（对应 sfjz_performance_indexes_pg_20261201.sql）
-- 事务边界：使用 CREATE/DROP INDEX CONCURRENTLY 在线无锁执行，严禁包裹在显式 BEGIN/COMMIT 事务块中；
--           请使用 psql -v ON_ERROR_STOP=1 在自动提交模式下逐条执行。
-- 回滚顺序：先重建原 12 条被清理索引并校验全部有效，再删除本次新增的 38 条索引，全程无数据损失。

-- ============================================================
-- 1. 恢复原 12 条旧索引
-- ============================================================
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_sf_witness_notice_internal_plan
    ON public.sf_witness_notice USING btree (internal_plan_id);

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_user_table_column_preference
    ON public.sys_user_table_column_preference USING btree (user_id, table_name);

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_sf_dict_type_type_status_menu
    ON public.sf_dict_type USING btree (dict_type, status, menu_id, dict_id);

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_work_contact_attachment_receipt_file
    ON public.sf_work_contact_attachment_receipt USING btree ("left"((file_name)::text, 191));

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_auth_audit_time
    ON public.sys_auth_audit USING btree (occurred_at, audit_id);

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_auth_audit_user_time
    ON public.sys_auth_audit USING btree (user_id, occurred_at, audit_id);

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_sys_workflow_task_assignee
    ON public.sys_workflow_task USING btree (assignee_user_id, task_status, instance_id);

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_workflow_task_notice
    ON public.sys_workflow_task USING btree (assignee_user_id, task_status, read_status, notify_time);

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_workflow_task_notify_due
    ON public.sys_workflow_task USING btree (notify_status, task_status, notify_time, task_id);

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_workflow_task_summary_due
    ON public.sys_workflow_task USING btree (assignee_user_id, record_type, del_flag, task_status, due_time);

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_workflow_task_summary_form_notify
    ON public.sys_workflow_task USING btree (assignee_user_id, record_type, del_flag, task_status, form_key, notify_time);

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_workflow_task_summary_form_done
    ON public.sys_workflow_task USING btree (assignee_user_id, record_type, del_flag, task_status, form_key, operate_time);

-- ============================================================
-- 2. 回滚前守卫：确认原 12 条索引已有效恢复
-- ============================================================
DO $$
DECLARE
    restored_indexes text[] := ARRAY[
        'idx_sf_witness_notice_internal_plan',
        'idx_user_table_column_preference',
        'idx_sf_dict_type_type_status_menu',
        'idx_work_contact_attachment_receipt_file',
        'idx_auth_audit_time',
        'idx_auth_audit_user_time',
        'idx_sys_workflow_task_assignee',
        'idx_workflow_task_notice',
        'idx_workflow_task_notify_due',
        'idx_workflow_task_summary_due',
        'idx_workflow_task_summary_form_notify',
        'idx_workflow_task_summary_form_done'
    ];
    missing_or_invalid text;
BEGIN
    SELECT string_agg(e.idx_name, ', ' ORDER BY e.idx_name)
    INTO missing_or_invalid
    FROM unnest(restored_indexes) AS e(idx_name)
    LEFT JOIN pg_class c ON c.relname = e.idx_name AND c.relkind = 'i'
    LEFT JOIN pg_namespace n ON n.oid = c.relnamespace AND n.nspname = 'public'
    LEFT JOIN pg_index i ON i.indexrelid = c.oid
    WHERE n.oid IS NULL OR NOT COALESCE(i.indisvalid, false) OR NOT COALESCE(i.indisready, false);

    IF missing_or_invalid IS NOT NULL THEN
        RAISE EXCEPTION '原索引未完整恢复，已中止删除新索引: %', missing_or_invalid;
    END IF;
END $$;

-- ============================================================
-- 3. 删除本次新增的全部 38 条索引（P0 + P1）
-- ============================================================
DROP INDEX CONCURRENTLY IF EXISTS public.idx_sys_dict_data_type_active;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_sf_dict_data_active_sort;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_workflow_log_operate_active;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_auth_audit_occurred_desc;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_sf_wpt_active_list_sort;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_sf_wpt_active_component;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_sf_nqp_scope_active_list;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_sf_nqp_version_root_active;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_sys_user_user_name_del;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_sys_user_dept_active;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_sys_menu_parent_active;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_sys_menu_perms_menu;

DROP INDEX CONCURRENTLY IF EXISTS public.idx_sf_wcar_file_name_receipt;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_workflow_instance_active_list;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_workflow_instance_form_create_active;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_workflow_config_form_key_active;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_workflow_snapshot_form_key_active;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_workflow_task_user_pending_desc;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_workflow_task_user_done_active;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_sf_iwp_active_list_desc;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_sf_iwp_active_creator_desc;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_sf_iwp_source_detail_active;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_sf_wn_active_category_desc;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_sf_wn_internal_active_desc;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_sf_dpd_active_dates;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_sf_dpd_plan_active_sort;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_sf_cpd_plan_active_sort;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_sf_qmr_active_list_desc;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_sf_rca_active_list_desc;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_sf_rca_work_contact_active;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_sf_wc_scope_active_desc;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_sf_wc_creator_active;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_sf_dqt_active_list_desc;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_sf_kb_doc_hot_active;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_sys_bn_update_time;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_sys_bn_rule_status_biz;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_sys_user_role_role_user;
DROP INDEX CONCURRENTLY IF EXISTS public.idx_sys_role_menu_menu_role;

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
