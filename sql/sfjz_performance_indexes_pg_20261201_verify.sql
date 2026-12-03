-- PostgreSQL 18+ 数据库性能索引优化只读核验脚本（对应 sfjz_performance_indexes_pg_20261201.sql）
SELECT current_database(), current_schema(), current_user, pg_size_pretty(pg_database_size(current_database())) AS db_size;

-- 1. 无效或未就绪索引检查（预期 0 行）
SELECT n.nspname, c.relname AS index_name, t.relname AS table_name, i.indisvalid, i.indisready
FROM pg_index i
JOIN pg_class c ON c.oid = i.indexrelid
JOIN pg_class t ON t.oid = i.indrelid
JOIN pg_namespace n ON n.oid = t.relnamespace
WHERE n.nspname = 'public' AND (NOT i.indisvalid OR NOT i.indisready);

-- 2. 新增 38 条索引存在性、有效性及实际体积核验（预期 38 行全为 valid=true）
WITH expected(idx_name) AS (
    VALUES
        ('idx_sys_dict_data_type_active'),
        ('idx_sf_dict_data_active_sort'),
        ('idx_workflow_log_operate_active'),
        ('idx_auth_audit_occurred_desc'),
        ('idx_sf_wpt_active_list_sort'),
        ('idx_sf_wpt_active_component'),
        ('idx_sf_nqp_scope_active_list'),
        ('idx_sf_nqp_version_root_active'),
        ('idx_sys_user_user_name_del'),
        ('idx_sys_user_dept_active'),
        ('idx_sys_menu_parent_active'),
        ('idx_sys_menu_perms_menu'),
        ('idx_sf_wcar_file_name_receipt'),
        ('idx_workflow_instance_active_list'),
        ('idx_workflow_instance_form_create_active'),
        ('idx_workflow_config_form_key_active'),
        ('idx_workflow_snapshot_form_key_active'),
        ('idx_workflow_task_user_pending_desc'),
        ('idx_workflow_task_user_done_active'),
        ('idx_sf_iwp_active_list_desc'),
        ('idx_sf_iwp_active_creator_desc'),
        ('idx_sf_iwp_source_detail_active'),
        ('idx_sf_wn_active_category_desc'),
        ('idx_sf_wn_internal_active_desc'),
        ('idx_sf_dpd_active_dates'),
        ('idx_sf_dpd_plan_active_sort'),
        ('idx_sf_cpd_plan_active_sort'),
        ('idx_sf_qmr_active_list_desc'),
        ('idx_sf_rca_active_list_desc'),
        ('idx_sf_rca_work_contact_active'),
        ('idx_sf_wc_scope_active_desc'),
        ('idx_sf_wc_creator_active'),
        ('idx_sf_dqt_active_list_desc'),
        ('idx_sf_kb_doc_hot_active'),
        ('idx_sys_bn_update_time'),
        ('idx_sys_bn_rule_status_biz'),
        ('idx_sys_user_role_role_user'),
        ('idx_sys_role_menu_menu_role')
)
SELECT
    e.idx_name,
    t.relname AS table_name,
    COALESCE(i.indisvalid, false) AS is_valid,
    COALESCE(i.indisready, false) AS is_ready,
    pg_size_pretty(COALESCE(pg_relation_size(c.oid), 0)) AS idx_size,
    COALESCE(pg_relation_size(c.oid), 0) AS idx_bytes
FROM expected e
LEFT JOIN pg_class c ON c.relname = e.idx_name AND c.relkind = 'i'
LEFT JOIN pg_namespace n ON n.oid = c.relnamespace AND n.nspname = 'public'
LEFT JOIN pg_index i ON i.indexrelid = c.oid
LEFT JOIN pg_class t ON t.oid = i.indrelid
ORDER BY idx_bytes DESC, e.idx_name;

-- 3. 已清理的 12 条冗余/失效索引残留检查（预期 0 行）
SELECT c.relname AS remaining_old_index, t.relname AS table_name
FROM pg_class c
JOIN pg_namespace n ON n.oid = c.relnamespace AND n.nspname = 'public'
JOIN pg_index i ON i.indexrelid = c.oid
JOIN pg_class t ON t.oid = i.indrelid
WHERE c.relname IN (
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
);

-- 4. SysNotificationMapper.xml 运行时自检的 3 条索引完整性确认（预期 3 行全为 valid=true）
SELECT c.relname AS protected_index, t.relname AS table_name, i.indisvalid, i.indisready
FROM pg_class c
JOIN pg_namespace n ON n.oid = c.relnamespace AND n.nspname = 'public'
JOIN pg_index i ON i.indexrelid = c.oid
JOIN pg_class t ON t.oid = i.indrelid
WHERE c.relname IN (
    'idx_workflow_task_user_deadline',
    'idx_workflow_task_refresh_due_soon',
    'idx_workflow_task_refresh_due'
)
ORDER BY c.relname;

-- 5. 受影响表索引体积汇总
SELECT
    t.relname AS table_name,
    (SELECT count(*) FROM pg_index i WHERE i.indrelid = t.oid) AS idx_cnt,
    pg_size_pretty(pg_indexes_size(t.oid)) AS idx_size,
    pg_indexes_size(t.oid) AS idx_bytes
FROM pg_class t
JOIN pg_namespace n ON n.oid = t.relnamespace AND n.nspname = 'public'
WHERE t.relname IN (
    'sys_dict_data','sf_dict_data','sf_dict_type','sys_workflow_log','sys_auth_audit',
    'sf_witness_point_template','sf_nuclear_quality_plan','sys_user','sys_menu',
    'sf_work_contact_attachment_receipt','sys_workflow_instance','sys_workflow_config',
    'sys_workflow_config_snapshot','sys_workflow_task','sf_internal_witness_plan',
    'sf_witness_notice','sf_dispatch_plan_detail','sf_component_plan_detail',
    'sf_quality_monitor_release','sf_rca_report','sf_work_contact','sf_dqt_upload_record',
    'sf_kb_document','sys_business_notification','sys_user_role','sys_role_menu',
    'sys_user_table_column_preference'
)
ORDER BY idx_bytes DESC;
