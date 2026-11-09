-- 上海电气监造 CMS：线上业务重置，PostgreSQL 18+，版本 20261106。
-- 破坏性且可重复执行：每次删除/重建清单内业务表，回填业务字典和无人员绑定的流程草稿。
-- 完整执行本文件；先停写、停止调度/邮件消费并完成备份。请阅读同名 .md 执行说明。
-- 只允许显式连接 sfjzcms；不建库、不连接来源库、不重置部门/用户/角色/Quartz。
-- 提交后的数据只能从备份恢复。任何失败都必须 ROLLBACK，禁止跳过失败语句继续执行。
-- 20261109 汇总修订：同一事务内包含不合格重发、归档附件来源、工作联系单个人办理附件升级。
BEGIN;
SET LOCAL client_encoding = 'UTF8';
SET LOCAL search_path = pg_catalog, public;
SET LOCAL TIME ZONE 'Asia/Shanghai';
SET LOCAL lock_timeout = '10s';
SET LOCAL statement_timeout = '10min';
SET LOCAL row_security = off;

CREATE TEMP TABLE reset_manifest(document jsonb NOT NULL) ON COMMIT DROP;
INSERT INTO reset_manifest VALUES ($reset_manifest${"version":"20261106","source":"47.113.184.171:5432/sfjzcms","exported_at":"2026-11-06T23:24:44.957725+08:00","reset":["sf_cnnc_quality_plan_change","sf_component_plan","sf_component_plan_detail","sf_dict_data","sf_dict_ref","sf_dict_type","sf_dispatch_import_log","sf_dispatch_import_log_error","sf_dispatch_plan","sf_dispatch_plan_detail","sf_document_archive_attachment","sf_document_archive_package","sf_document_archive_point","sf_dqt_upload_record","sf_internal_witness_plan","sf_kb_attachment","sf_kb_attachment_access_audit","sf_kb_document","sf_kb_document_revision","sf_kb_document_tag","sf_kb_migration_state","sf_kb_search_daily","sf_monthly_report","sf_monthly_report_staff","sf_nuclear_quality_plan","sf_nuclear_quality_plan_edit_record","sf_quality_monitor_release","sf_rca_report","sf_supervision_agreement","sf_supplier_witness_plan","sf_supplier_witness_plan_log","sf_witness_notice","sf_witness_point_template","sf_work_area_staff","sf_work_area_staff_user","sf_work_contact","sf_work_contact_attachment_receipt","sf_work_contact_dqt_source","sys_workflow_config","sys_workflow_config_snapshot","sys_workflow_instance","sys_workflow_log","sys_workflow_message","sys_workflow_message_recipient","sys_workflow_task"],"protected":["qrtz_blob_triggers","qrtz_calendars","qrtz_cron_triggers","qrtz_fired_triggers","qrtz_job_details","qrtz_locks","qrtz_paused_trigger_grps","qrtz_scheduler_state","qrtz_simple_triggers","qrtz_simprop_triggers","qrtz_triggers","sys_auth_audit","sys_business_notification","sys_dept","sys_dict_data","sys_dict_type","sys_form_code","sys_mail_attempt","sys_mail_scan_cursor","sys_mail_task","sys_mail_template","sys_menu","sys_notification_rule","sys_notification_rule_recipient","sys_notification_sync_job","sys_notification_user_state","sys_role","sys_role_dept","sys_role_menu","sys_table_column_default","sys_table_form_field_default","sys_user","sys_user_page_style_preference","sys_user_role","sys_user_table_column_preference"],"menus":[{"menu_id":100,"perms":"system:user:list","component":"system/user/index","menu_type":"C"},{"menu_id":106,"perms":"system:businessDict:list","component":"system/BusinessDict/index","menu_type":"C"},{"menu_id":144,"perms":"basicSettings:witnessTemplate:list","component":"basicSettings/witnessTemplate/index","menu_type":"C"},{"menu_id":151,"perms":"system:workflowConfig:list","component":"system/WorkflowConfig/index","menu_type":"C"},{"menu_id":152,"perms":"planManagement:componentPlan:list","component":"planManagement/componentPlan/index","menu_type":"C"},{"menu_id":153,"perms":"planManagement:nuclearQualityPlan:list","component":"planManagement/nuclearQualityPlan/index","menu_type":"C"},{"menu_id":154,"perms":"basicSettings:supervisionAgreement:list","component":"basicSettings/supervisionAgreement/index","menu_type":"C"},{"menu_id":155,"perms":"planManagement:qualityMonitorRelease:list","component":"planManagement/qualityMonitorRelease/index","menu_type":"C"},{"menu_id":156,"perms":"planManagement:rca:list","component":"planManagement/rca/index","menu_type":"C"},{"menu_id":157,"perms":"planManagement:witnessNotice:query","component":"planManagement/witnessNotice/index","menu_type":"C"},{"menu_id":158,"perms":"planManagement:internalWitnessPlan:list","component":"planManagement/internalWitnessPlan/index","menu_type":"C"},{"menu_id":164,"perms":"basicSettings:workArea:list","component":"basicSettings/workArea/index","menu_type":"C"},{"menu_id":169,"perms":"planManagement:productionSchedule:list","component":"planManagement/productionSchedule/index","menu_type":"C"},{"menu_id":189,"perms":"planManagement:cnncQualityPlanChange:list","component":"planManagement/cnncQualityPlanChange/index","menu_type":"C"},{"menu_id":221,"perms":"workContact:internalContact:list","component":"workContact/index","menu_type":"C"},{"menu_id":265,"perms":"knowledgeBase:document:list","component":"KnowledgeBase/index","menu_type":"C"},{"menu_id":273,"perms":"planManagement:supplierWitnessPlan:list","component":"planManagement/supplierWitnessPlan/index","menu_type":"C"}],"sequences":[{"table_name":"sf_cnnc_quality_plan_change","column_name":"change_id","sequence_name":"sf_cnnc_quality_plan_change_change_id_seq","seqstart":1,"seqincrement":1,"seqmin":1,"seqmax":9223372036854775807,"seqcache":1,"seqcycle":false},{"table_name":"sf_component_plan","column_name":"plan_id","sequence_name":"sf_component_plan_plan_id_seq","seqstart":1,"seqincrement":1,"seqmin":1,"seqmax":9223372036854775807,"seqcache":1,"seqcycle":false},{"table_name":"sf_component_plan_detail","column_name":"detail_id","sequence_name":"sf_component_plan_detail_detail_id_seq","seqstart":1,"seqincrement":1,"seqmin":1,"seqmax":9223372036854775807,"seqcache":1,"seqcycle":false},{"table_name":"sf_dict_data","column_name":"dict_code","sequence_name":"sf_dict_data_dict_code_seq","seqstart":1,"seqincrement":1,"seqmin":1,"seqmax":9223372036854775807,"seqcache":1,"seqcycle":false},{"table_name":"sf_dict_ref","column_name":"ref_id","sequence_name":"sf_dict_ref_ref_id_seq","seqstart":1,"seqincrement":1,"seqmin":1,"seqmax":9223372036854775807,"seqcache":1,"seqcycle":false},{"table_name":"sf_dict_type","column_name":"dict_id","sequence_name":"sf_dict_type_dict_id_seq","seqstart":1,"seqincrement":1,"seqmin":1,"seqmax":9223372036854775807,"seqcache":1,"seqcycle":false},{"table_name":"sf_dispatch_import_log","column_name":"log_id","sequence_name":"sf_dispatch_import_log_log_id_seq","seqstart":1,"seqincrement":1,"seqmin":1,"seqmax":9223372036854775807,"seqcache":1,"seqcycle":false},{"table_name":"sf_dispatch_import_log_error","column_name":"error_id","sequence_name":"sf_dispatch_import_log_error_error_id_seq","seqstart":1,"seqincrement":1,"seqmin":1,"seqmax":9223372036854775807,"seqcache":1,"seqcycle":false},{"table_name":"sf_dispatch_plan","column_name":"plan_id","sequence_name":"sf_dispatch_plan_plan_id_seq","seqstart":1,"seqincrement":1,"seqmin":1,"seqmax":9223372036854775807,"seqcache":1,"seqcycle":false},{"table_name":"sf_dispatch_plan_detail","column_name":"detail_id","sequence_name":"sf_dispatch_plan_detail_detail_id_seq","seqstart":1,"seqincrement":1,"seqmin":1,"seqmax":9223372036854775807,"seqcache":1,"seqcycle":false},{"table_name":"sf_document_archive_attachment","column_name":"attachment_id","sequence_name":"sf_document_archive_attachment_attachment_id_seq","seqstart":1,"seqincrement":1,"seqmin":1,"seqmax":9223372036854775807,"seqcache":1,"seqcycle":false},{"table_name":"sf_document_archive_package","column_name":"package_id","sequence_name":"sf_document_archive_package_package_id_seq","seqstart":1,"seqincrement":1,"seqmin":1,"seqmax":9223372036854775807,"seqcache":1,"seqcycle":false},{"table_name":"sf_document_archive_point","column_name":"point_id","sequence_name":"sf_document_archive_point_point_id_seq","seqstart":1,"seqincrement":1,"seqmin":1,"seqmax":9223372036854775807,"seqcache":1,"seqcycle":false},{"table_name":"sf_dqt_upload_record","column_name":"upload_id","sequence_name":"sf_dqt_upload_record_upload_id_seq","seqstart":1,"seqincrement":1,"seqmin":1,"seqmax":9223372036854775807,"seqcache":1,"seqcycle":false},{"table_name":"sf_internal_witness_plan","column_name":"plan_id","sequence_name":"sf_internal_witness_plan_plan_id_seq","seqstart":1,"seqincrement":1,"seqmin":1,"seqmax":9223372036854775807,"seqcache":1,"seqcycle":false},{"table_name":"sf_kb_attachment","column_name":"attachment_id","sequence_name":"sf_kb_attachment_attachment_id_seq","seqstart":1,"seqincrement":1,"seqmin":1,"seqmax":9223372036854775807,"seqcache":1,"seqcycle":false},{"table_name":"sf_kb_attachment_access_audit","column_name":"audit_id","sequence_name":"sf_kb_attachment_access_audit_audit_id_seq","seqstart":1,"seqincrement":1,"seqmin":1,"seqmax":9223372036854775807,"seqcache":1,"seqcycle":false},{"table_name":"sf_kb_document","column_name":"document_id","sequence_name":"sf_kb_document_document_id_seq","seqstart":1,"seqincrement":1,"seqmin":1,"seqmax":9223372036854775807,"seqcache":1,"seqcycle":false},{"table_name":"sf_kb_document_revision","column_name":"revision_id","sequence_name":"sf_kb_document_revision_revision_id_seq","seqstart":1,"seqincrement":1,"seqmin":1,"seqmax":9223372036854775807,"seqcache":1,"seqcycle":false},{"table_name":"sf_kb_document_tag","column_name":"tag_id","sequence_name":"sf_kb_document_tag_tag_id_seq","seqstart":1,"seqincrement":1,"seqmin":1,"seqmax":9223372036854775807,"seqcache":1,"seqcycle":false},{"table_name":"sf_monthly_report","column_name":"report_id","sequence_name":"sf_monthly_report_report_id_seq","seqstart":1,"seqincrement":1,"seqmin":1,"seqmax":9223372036854775807,"seqcache":1,"seqcycle":false},{"table_name":"sf_monthly_report_staff","column_name":"staff_id","sequence_name":"sf_monthly_report_staff_staff_id_seq","seqstart":1,"seqincrement":1,"seqmin":1,"seqmax":9223372036854775807,"seqcache":1,"seqcycle":false},{"table_name":"sf_nuclear_quality_plan","column_name":"plan_id","sequence_name":"sf_nuclear_quality_plan_plan_id_seq","seqstart":1,"seqincrement":1,"seqmin":1,"seqmax":9223372036854775807,"seqcache":1,"seqcycle":false},{"table_name":"sf_nuclear_quality_plan_edit_record","column_name":"record_id","sequence_name":"sf_nuclear_quality_plan_edit_record_record_id_seq","seqstart":1,"seqincrement":1,"seqmin":1,"seqmax":9223372036854775807,"seqcache":1,"seqcycle":false},{"table_name":"sf_quality_monitor_release","column_name":"release_id","sequence_name":"sf_quality_monitor_release_release_id_seq","seqstart":1,"seqincrement":1,"seqmin":1,"seqmax":9223372036854775807,"seqcache":1,"seqcycle":false},{"table_name":"sf_rca_report","column_name":"report_id","sequence_name":"sf_rca_report_report_id_seq","seqstart":1,"seqincrement":1,"seqmin":1,"seqmax":9223372036854775807,"seqcache":1,"seqcycle":false},{"table_name":"sf_supervision_agreement","column_name":"agreement_id","sequence_name":"sf_supervision_agreement_agreement_id_seq","seqstart":1,"seqincrement":1,"seqmin":1,"seqmax":9223372036854775807,"seqcache":1,"seqcycle":false},{"table_name":"sf_supplier_witness_plan","column_name":"plan_id","sequence_name":"sf_supplier_witness_plan_plan_id_seq","seqstart":1,"seqincrement":1,"seqmin":1,"seqmax":9223372036854775807,"seqcache":1,"seqcycle":false},{"table_name":"sf_supplier_witness_plan_log","column_name":"log_id","sequence_name":"sf_supplier_witness_plan_log_log_id_seq","seqstart":1,"seqincrement":1,"seqmin":1,"seqmax":9223372036854775807,"seqcache":1,"seqcycle":false},{"table_name":"sf_witness_notice","column_name":"notice_id","sequence_name":"sf_witness_notice_notice_id_seq","seqstart":1,"seqincrement":1,"seqmin":1,"seqmax":9223372036854775807,"seqcache":1,"seqcycle":false},{"table_name":"sf_witness_point_template","column_name":"template_id","sequence_name":"sf_witness_point_template_template_id_seq","seqstart":1,"seqincrement":1,"seqmin":1,"seqmax":9223372036854775807,"seqcache":1,"seqcycle":false},{"table_name":"sf_work_area_staff","column_name":"config_id","sequence_name":"sf_work_area_staff_config_id_seq","seqstart":1,"seqincrement":1,"seqmin":1,"seqmax":9223372036854775807,"seqcache":1,"seqcycle":false},{"table_name":"sf_work_area_staff_user","column_name":"rel_id","sequence_name":"sf_work_area_staff_user_rel_id_seq","seqstart":1,"seqincrement":1,"seqmin":1,"seqmax":9223372036854775807,"seqcache":1,"seqcycle":false},{"table_name":"sf_work_contact","column_name":"contact_id","sequence_name":"sf_work_contact_contact_id_seq","seqstart":1,"seqincrement":1,"seqmin":1,"seqmax":9223372036854775807,"seqcache":1,"seqcycle":false},{"table_name":"sf_work_contact_attachment_receipt","column_name":"receipt_id","sequence_name":"sf_work_contact_attachment_receipt_receipt_id_seq","seqstart":1,"seqincrement":1,"seqmin":1,"seqmax":9223372036854775807,"seqcache":1,"seqcycle":false},{"table_name":"sf_work_contact_dqt_source","column_name":"relation_id","sequence_name":"sf_work_contact_dqt_source_relation_id_seq","seqstart":1,"seqincrement":1,"seqmin":1,"seqmax":9223372036854775807,"seqcache":1,"seqcycle":false},{"table_name":"sys_workflow_config","column_name":"config_id","sequence_name":"sys_workflow_config_config_id_seq","seqstart":1,"seqincrement":1,"seqmin":1,"seqmax":9223372036854775807,"seqcache":1,"seqcycle":false},{"table_name":"sys_workflow_config_snapshot","column_name":"snapshot_id","sequence_name":"sys_workflow_config_snapshot_snapshot_id_seq","seqstart":1,"seqincrement":1,"seqmin":1,"seqmax":9223372036854775807,"seqcache":1,"seqcycle":false},{"table_name":"sys_workflow_instance","column_name":"instance_id","sequence_name":"sys_workflow_instance_instance_id_seq","seqstart":1,"seqincrement":1,"seqmin":1,"seqmax":9223372036854775807,"seqcache":1,"seqcycle":false},{"table_name":"sys_workflow_log","column_name":"log_id","sequence_name":"sys_workflow_log_log_id_seq","seqstart":1,"seqincrement":1,"seqmin":1,"seqmax":9223372036854775807,"seqcache":1,"seqcycle":false},{"table_name":"sys_workflow_message","column_name":"message_id","sequence_name":"sys_workflow_message_message_id_seq","seqstart":1,"seqincrement":1,"seqmin":1,"seqmax":9223372036854775807,"seqcache":1,"seqcycle":false},{"table_name":"sys_workflow_message_recipient","column_name":"recipient_id","sequence_name":"sys_workflow_message_recipient_recipient_id_seq","seqstart":1,"seqincrement":1,"seqmin":1,"seqmax":9223372036854775807,"seqcache":1,"seqcycle":false},{"table_name":"sys_workflow_task","column_name":"task_id","sequence_name":"sys_workflow_task_task_id_seq","seqstart":1,"seqincrement":1,"seqmin":1,"seqmax":9223372036854775807,"seqcache":1,"seqcycle":false}],"functions":[{"signature":"sf_audit_resolve_display_name(character varying)","digest":"c747c4ac5551fe0a69a7a441cd128465"},{"signature":"sf_audit_resolve_user_id(character varying)","digest":"0014f0df08ed8a78cc8c4fd3f74f7e1f"},{"signature":"sf_business_text_normalize_compact(text)","digest":"4b4d7287b5f2de2b107225886358ba8e"},{"signature":"sf_business_text_normalize_text(text)","digest":"71094431bf8ed8875db6c2cbf7c589fb"},{"signature":"sfjz_audit_stamp()","digest":"6725467142a1d598cb1e08552d4dccd0"},{"signature":"sfjz_mysql_unsigned(text)","digest":"1394cb91ae9e9a90d245111f889616e2"},{"signature":"sfjz_task_notification_version()","digest":"8ec7ee70b3d29621d31f7c94b00e9678"},{"signature":"sfjz_timestamp_assignment()","digest":"efa3be2b929f6505f57303b457936c13"},{"signature":"sfjz_touch_timestamp()","digest":"83d7acb45be92fa017626db3a104900a"},{"signature":"sp_sfjz_guard_required_new_value(character varying,character varying,character varying)","digest":"70234a698efa71534f2ca7a5cbf8c3d7"},{"signature":"sp_sfjz_guard_unmapped_old_value(character varying,character varying,character varying,character varying)","digest":"3579cb700b72b0514a263ae69b35bb92"}],"collations":[{"collname":"sfjz_ai_ci","collprovider":"i","collisdeterministic":false,"colllocale":"und-u-ks-level1","collcollate":null,"collctype":null}],"triggers":[{"table_name":"sf_cnnc_quality_plan_change","tgname":"trg_audit_sf_cnnc_quality_plan_change_bi","definition":"CREATE TRIGGER trg_audit_sf_cnnc_quality_plan_change_bi BEFORE INSERT ON public.sf_cnnc_quality_plan_change FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('1', '1', '0')"},{"table_name":"sf_cnnc_quality_plan_change","tgname":"trg_audit_sf_cnnc_quality_plan_change_bu","definition":"CREATE TRIGGER trg_audit_sf_cnnc_quality_plan_change_bu BEFORE UPDATE ON public.sf_cnnc_quality_plan_change FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('0', '0', '1')"},{"table_name":"sf_component_plan","tgname":"trg_audit_sf_component_plan_bi","definition":"CREATE TRIGGER trg_audit_sf_component_plan_bi BEFORE INSERT ON public.sf_component_plan FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('1', '1', '0')"},{"table_name":"sf_component_plan","tgname":"trg_audit_sf_component_plan_bu","definition":"CREATE TRIGGER trg_audit_sf_component_plan_bu BEFORE UPDATE ON public.sf_component_plan FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('0', '0', '1')"},{"table_name":"sf_component_plan_detail","tgname":"trg_audit_sf_component_plan_detail_bi","definition":"CREATE TRIGGER trg_audit_sf_component_plan_detail_bi BEFORE INSERT ON public.sf_component_plan_detail FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('1', '1', '0')"},{"table_name":"sf_component_plan_detail","tgname":"trg_audit_sf_component_plan_detail_bu","definition":"CREATE TRIGGER trg_audit_sf_component_plan_detail_bu BEFORE UPDATE ON public.sf_component_plan_detail FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('0', '0', '1')"},{"table_name":"sf_dict_data","tgname":"trg_audit_sf_dict_data_bi","definition":"CREATE TRIGGER trg_audit_sf_dict_data_bi BEFORE INSERT ON public.sf_dict_data FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('1', '1', '0')"},{"table_name":"sf_dict_data","tgname":"trg_audit_sf_dict_data_bu","definition":"CREATE TRIGGER trg_audit_sf_dict_data_bu BEFORE UPDATE ON public.sf_dict_data FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('0', '0', '1')"},{"table_name":"sf_dict_ref","tgname":"trg_audit_sf_dict_ref_bi","definition":"CREATE TRIGGER trg_audit_sf_dict_ref_bi BEFORE INSERT ON public.sf_dict_ref FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('1', '0', '0')"},{"table_name":"sf_dict_ref","tgname":"trg_audit_sf_dict_ref_bu","definition":"CREATE TRIGGER trg_audit_sf_dict_ref_bu BEFORE UPDATE ON public.sf_dict_ref FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('0', '0', '0')"},{"table_name":"sf_dict_type","tgname":"trg_audit_sf_dict_type_bi","definition":"CREATE TRIGGER trg_audit_sf_dict_type_bi BEFORE INSERT ON public.sf_dict_type FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('1', '1', '0')"},{"table_name":"sf_dict_type","tgname":"trg_audit_sf_dict_type_bu","definition":"CREATE TRIGGER trg_audit_sf_dict_type_bu BEFORE UPDATE ON public.sf_dict_type FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('0', '0', '1')"},{"table_name":"sf_dispatch_plan","tgname":"trg_audit_sf_dispatch_plan_bi","definition":"CREATE TRIGGER trg_audit_sf_dispatch_plan_bi BEFORE INSERT ON public.sf_dispatch_plan FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('1', '1', '0')"},{"table_name":"sf_dispatch_plan","tgname":"trg_audit_sf_dispatch_plan_bu","definition":"CREATE TRIGGER trg_audit_sf_dispatch_plan_bu BEFORE UPDATE ON public.sf_dispatch_plan FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('0', '0', '1')"},{"table_name":"sf_dispatch_plan_detail","tgname":"trg_audit_sf_dispatch_plan_detail_bi","definition":"CREATE TRIGGER trg_audit_sf_dispatch_plan_detail_bi BEFORE INSERT ON public.sf_dispatch_plan_detail FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('1', '1', '0')"},{"table_name":"sf_dispatch_plan_detail","tgname":"trg_audit_sf_dispatch_plan_detail_bu","definition":"CREATE TRIGGER trg_audit_sf_dispatch_plan_detail_bu BEFORE UPDATE ON public.sf_dispatch_plan_detail FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('0', '0', '1')"},{"table_name":"sf_document_archive_attachment","tgname":"aa_sfjz_timestamp_sf_document_archive_attachment","definition":"CREATE TRIGGER aa_sfjz_timestamp_sf_document_archive_attachment BEFORE UPDATE ON public.sf_document_archive_attachment FOR EACH STATEMENT EXECUTE FUNCTION sfjz_timestamp_assignment('0')"},{"table_name":"sf_document_archive_attachment","tgname":"ab_sfjz_timestamp_sf_document_archive_attachment","definition":"CREATE TRIGGER ab_sfjz_timestamp_sf_document_archive_attachment BEFORE UPDATE OF update_time ON public.sf_document_archive_attachment FOR EACH STATEMENT EXECUTE FUNCTION sfjz_timestamp_assignment('1')"},{"table_name":"sf_document_archive_attachment","tgname":"trg_audit_sf_document_archive_attachment_bi","definition":"CREATE TRIGGER trg_audit_sf_document_archive_attachment_bi BEFORE INSERT ON public.sf_document_archive_attachment FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('1', '1', '0')"},{"table_name":"sf_document_archive_attachment","tgname":"trg_audit_sf_document_archive_attachment_bu","definition":"CREATE TRIGGER trg_audit_sf_document_archive_attachment_bu BEFORE UPDATE ON public.sf_document_archive_attachment FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('0', '0', '1')"},{"table_name":"sf_document_archive_attachment","tgname":"zz_sfjz_touch_sf_document_archive_attachment","definition":"CREATE TRIGGER zz_sfjz_touch_sf_document_archive_attachment BEFORE UPDATE ON public.sf_document_archive_attachment FOR EACH ROW EXECUTE FUNCTION sfjz_touch_timestamp('second')"},{"table_name":"sf_document_archive_package","tgname":"aa_sfjz_timestamp_sf_document_archive_package","definition":"CREATE TRIGGER aa_sfjz_timestamp_sf_document_archive_package BEFORE UPDATE ON public.sf_document_archive_package FOR EACH STATEMENT EXECUTE FUNCTION sfjz_timestamp_assignment('0')"},{"table_name":"sf_document_archive_package","tgname":"ab_sfjz_timestamp_sf_document_archive_package","definition":"CREATE TRIGGER ab_sfjz_timestamp_sf_document_archive_package BEFORE UPDATE OF update_time ON public.sf_document_archive_package FOR EACH STATEMENT EXECUTE FUNCTION sfjz_timestamp_assignment('1')"},{"table_name":"sf_document_archive_package","tgname":"trg_audit_sf_document_archive_package_bi","definition":"CREATE TRIGGER trg_audit_sf_document_archive_package_bi BEFORE INSERT ON public.sf_document_archive_package FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('1', '1', '0')"},{"table_name":"sf_document_archive_package","tgname":"trg_audit_sf_document_archive_package_bu","definition":"CREATE TRIGGER trg_audit_sf_document_archive_package_bu BEFORE UPDATE ON public.sf_document_archive_package FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('0', '0', '1')"},{"table_name":"sf_document_archive_package","tgname":"zz_sfjz_touch_sf_document_archive_package","definition":"CREATE TRIGGER zz_sfjz_touch_sf_document_archive_package BEFORE UPDATE ON public.sf_document_archive_package FOR EACH ROW EXECUTE FUNCTION sfjz_touch_timestamp('second')"},{"table_name":"sf_document_archive_point","tgname":"aa_sfjz_timestamp_sf_document_archive_point","definition":"CREATE TRIGGER aa_sfjz_timestamp_sf_document_archive_point BEFORE UPDATE ON public.sf_document_archive_point FOR EACH STATEMENT EXECUTE FUNCTION sfjz_timestamp_assignment('0')"},{"table_name":"sf_document_archive_point","tgname":"ab_sfjz_timestamp_sf_document_archive_point","definition":"CREATE TRIGGER ab_sfjz_timestamp_sf_document_archive_point BEFORE UPDATE OF update_time ON public.sf_document_archive_point FOR EACH STATEMENT EXECUTE FUNCTION sfjz_timestamp_assignment('1')"},{"table_name":"sf_document_archive_point","tgname":"trg_audit_sf_document_archive_point_bi","definition":"CREATE TRIGGER trg_audit_sf_document_archive_point_bi BEFORE INSERT ON public.sf_document_archive_point FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('1', '1', '0')"},{"table_name":"sf_document_archive_point","tgname":"trg_audit_sf_document_archive_point_bu","definition":"CREATE TRIGGER trg_audit_sf_document_archive_point_bu BEFORE UPDATE ON public.sf_document_archive_point FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('0', '0', '1')"},{"table_name":"sf_document_archive_point","tgname":"zz_sfjz_touch_sf_document_archive_point","definition":"CREATE TRIGGER zz_sfjz_touch_sf_document_archive_point BEFORE UPDATE ON public.sf_document_archive_point FOR EACH ROW EXECUTE FUNCTION sfjz_touch_timestamp('second')"},{"table_name":"sf_dqt_upload_record","tgname":"trg_audit_sf_dqt_upload_record_bi","definition":"CREATE TRIGGER trg_audit_sf_dqt_upload_record_bi BEFORE INSERT ON public.sf_dqt_upload_record FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('1', '1', '0')"},{"table_name":"sf_dqt_upload_record","tgname":"trg_audit_sf_dqt_upload_record_bu","definition":"CREATE TRIGGER trg_audit_sf_dqt_upload_record_bu BEFORE UPDATE ON public.sf_dqt_upload_record FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('0', '0', '1')"},{"table_name":"sf_internal_witness_plan","tgname":"trg_audit_sf_internal_witness_plan_bi","definition":"CREATE TRIGGER trg_audit_sf_internal_witness_plan_bi BEFORE INSERT ON public.sf_internal_witness_plan FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('1', '1', '0')"},{"table_name":"sf_internal_witness_plan","tgname":"trg_audit_sf_internal_witness_plan_bu","definition":"CREATE TRIGGER trg_audit_sf_internal_witness_plan_bu BEFORE UPDATE ON public.sf_internal_witness_plan FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('0', '0', '1')"},{"table_name":"sf_kb_attachment","tgname":"trg_audit_sf_kb_attachment_bi","definition":"CREATE TRIGGER trg_audit_sf_kb_attachment_bi BEFORE INSERT ON public.sf_kb_attachment FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('1', '1', '0')"},{"table_name":"sf_kb_attachment","tgname":"trg_audit_sf_kb_attachment_bu","definition":"CREATE TRIGGER trg_audit_sf_kb_attachment_bu BEFORE UPDATE ON public.sf_kb_attachment FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('0', '0', '1')"},{"table_name":"sf_kb_document","tgname":"trg_audit_sf_kb_document_bi","definition":"CREATE TRIGGER trg_audit_sf_kb_document_bi BEFORE INSERT ON public.sf_kb_document FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('1', '1', '0')"},{"table_name":"sf_kb_document","tgname":"trg_audit_sf_kb_document_bu","definition":"CREATE TRIGGER trg_audit_sf_kb_document_bu BEFORE UPDATE ON public.sf_kb_document FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('0', '0', '1')"},{"table_name":"sf_kb_document_revision","tgname":"trg_audit_sf_kb_document_revision_bi","definition":"CREATE TRIGGER trg_audit_sf_kb_document_revision_bi BEFORE INSERT ON public.sf_kb_document_revision FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('1', '0', '0')"},{"table_name":"sf_kb_document_revision","tgname":"trg_audit_sf_kb_document_revision_bu","definition":"CREATE TRIGGER trg_audit_sf_kb_document_revision_bu BEFORE UPDATE ON public.sf_kb_document_revision FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('0', '0', '0')"},{"table_name":"sf_kb_document_tag","tgname":"trg_audit_sf_kb_document_tag_bi","definition":"CREATE TRIGGER trg_audit_sf_kb_document_tag_bi BEFORE INSERT ON public.sf_kb_document_tag FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('1', '1', '0')"},{"table_name":"sf_kb_document_tag","tgname":"trg_audit_sf_kb_document_tag_bu","definition":"CREATE TRIGGER trg_audit_sf_kb_document_tag_bu BEFORE UPDATE ON public.sf_kb_document_tag FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('0', '0', '1')"},{"table_name":"sf_nuclear_quality_plan","tgname":"trg_audit_sf_nuclear_quality_plan_bi","definition":"CREATE TRIGGER trg_audit_sf_nuclear_quality_plan_bi BEFORE INSERT ON public.sf_nuclear_quality_plan FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('1', '1', '0')"},{"table_name":"sf_nuclear_quality_plan","tgname":"trg_audit_sf_nuclear_quality_plan_bu","definition":"CREATE TRIGGER trg_audit_sf_nuclear_quality_plan_bu BEFORE UPDATE ON public.sf_nuclear_quality_plan FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('0', '0', '1')"},{"table_name":"sf_quality_monitor_release","tgname":"trg_audit_sf_quality_monitor_release_bi","definition":"CREATE TRIGGER trg_audit_sf_quality_monitor_release_bi BEFORE INSERT ON public.sf_quality_monitor_release FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('1', '1', '0')"},{"table_name":"sf_quality_monitor_release","tgname":"trg_audit_sf_quality_monitor_release_bu","definition":"CREATE TRIGGER trg_audit_sf_quality_monitor_release_bu BEFORE UPDATE ON public.sf_quality_monitor_release FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('0', '0', '1')"},{"table_name":"sf_rca_report","tgname":"trg_audit_sf_rca_report_bi","definition":"CREATE TRIGGER trg_audit_sf_rca_report_bi BEFORE INSERT ON public.sf_rca_report FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('1', '1', '0')"},{"table_name":"sf_rca_report","tgname":"trg_audit_sf_rca_report_bu","definition":"CREATE TRIGGER trg_audit_sf_rca_report_bu BEFORE UPDATE ON public.sf_rca_report FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('0', '0', '1')"},{"table_name":"sf_supervision_agreement","tgname":"trg_audit_sf_supervision_agreement_bi","definition":"CREATE TRIGGER trg_audit_sf_supervision_agreement_bi BEFORE INSERT ON public.sf_supervision_agreement FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('1', '1', '0')"},{"table_name":"sf_supervision_agreement","tgname":"trg_audit_sf_supervision_agreement_bu","definition":"CREATE TRIGGER trg_audit_sf_supervision_agreement_bu BEFORE UPDATE ON public.sf_supervision_agreement FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('0', '0', '1')"},{"table_name":"sf_supplier_witness_plan","tgname":"trg_audit_sf_supplier_witness_plan_bi","definition":"CREATE TRIGGER trg_audit_sf_supplier_witness_plan_bi BEFORE INSERT ON public.sf_supplier_witness_plan FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('1', '1', '0')"},{"table_name":"sf_supplier_witness_plan","tgname":"trg_audit_sf_supplier_witness_plan_bu","definition":"CREATE TRIGGER trg_audit_sf_supplier_witness_plan_bu BEFORE UPDATE ON public.sf_supplier_witness_plan FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('0', '0', '1')"},{"table_name":"sf_witness_notice","tgname":"trg_audit_sf_witness_notice_bi","definition":"CREATE TRIGGER trg_audit_sf_witness_notice_bi BEFORE INSERT ON public.sf_witness_notice FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('1', '1', '0')"},{"table_name":"sf_witness_notice","tgname":"trg_audit_sf_witness_notice_bu","definition":"CREATE TRIGGER trg_audit_sf_witness_notice_bu BEFORE UPDATE ON public.sf_witness_notice FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('0', '0', '1')"},{"table_name":"sf_witness_point_template","tgname":"trg_audit_sf_witness_point_template_bi","definition":"CREATE TRIGGER trg_audit_sf_witness_point_template_bi BEFORE INSERT ON public.sf_witness_point_template FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('1', '1', '0')"},{"table_name":"sf_witness_point_template","tgname":"trg_audit_sf_witness_point_template_bu","definition":"CREATE TRIGGER trg_audit_sf_witness_point_template_bu BEFORE UPDATE ON public.sf_witness_point_template FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('0', '0', '1')"},{"table_name":"sf_work_area_staff","tgname":"trg_audit_sf_work_area_staff_bi","definition":"CREATE TRIGGER trg_audit_sf_work_area_staff_bi BEFORE INSERT ON public.sf_work_area_staff FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('1', '1', '0')"},{"table_name":"sf_work_area_staff","tgname":"trg_audit_sf_work_area_staff_bu","definition":"CREATE TRIGGER trg_audit_sf_work_area_staff_bu BEFORE UPDATE ON public.sf_work_area_staff FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('0', '0', '1')"},{"table_name":"sf_work_contact","tgname":"trg_audit_sf_work_contact_bi","definition":"CREATE TRIGGER trg_audit_sf_work_contact_bi BEFORE INSERT ON public.sf_work_contact FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('1', '1', '0')"},{"table_name":"sf_work_contact","tgname":"trg_audit_sf_work_contact_bu","definition":"CREATE TRIGGER trg_audit_sf_work_contact_bu BEFORE UPDATE ON public.sf_work_contact FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('0', '0', '1')"},{"table_name":"sf_work_contact_attachment_receipt","tgname":"trg_audit_sf_work_contact_attachment_receipt_bi","definition":"CREATE TRIGGER trg_audit_sf_work_contact_attachment_receipt_bi BEFORE INSERT ON public.sf_work_contact_attachment_receipt FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('1', '0', '0')"},{"table_name":"sf_work_contact_attachment_receipt","tgname":"trg_audit_sf_work_contact_attachment_receipt_bu","definition":"CREATE TRIGGER trg_audit_sf_work_contact_attachment_receipt_bu BEFORE UPDATE ON public.sf_work_contact_attachment_receipt FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('0', '0', '0')"},{"table_name":"sf_work_contact_dqt_source","tgname":"trg_audit_sf_work_contact_dqt_source_bi","definition":"CREATE TRIGGER trg_audit_sf_work_contact_dqt_source_bi BEFORE INSERT ON public.sf_work_contact_dqt_source FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('1', '1', '0')"},{"table_name":"sf_work_contact_dqt_source","tgname":"trg_audit_sf_work_contact_dqt_source_bu","definition":"CREATE TRIGGER trg_audit_sf_work_contact_dqt_source_bu BEFORE UPDATE ON public.sf_work_contact_dqt_source FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('0', '0', '1')"},{"table_name":"sys_workflow_config","tgname":"trg_audit_sys_workflow_config_bi","definition":"CREATE TRIGGER trg_audit_sys_workflow_config_bi BEFORE INSERT ON public.sys_workflow_config FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('1', '1', '0')"},{"table_name":"sys_workflow_config","tgname":"trg_audit_sys_workflow_config_bu","definition":"CREATE TRIGGER trg_audit_sys_workflow_config_bu BEFORE UPDATE ON public.sys_workflow_config FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('0', '0', '1')"},{"table_name":"sys_workflow_config_snapshot","tgname":"trg_audit_sys_workflow_config_snapshot_bi","definition":"CREATE TRIGGER trg_audit_sys_workflow_config_snapshot_bi BEFORE INSERT ON public.sys_workflow_config_snapshot FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('1', '0', '0')"},{"table_name":"sys_workflow_config_snapshot","tgname":"trg_audit_sys_workflow_config_snapshot_bu","definition":"CREATE TRIGGER trg_audit_sys_workflow_config_snapshot_bu BEFORE UPDATE ON public.sys_workflow_config_snapshot FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('0', '0', '0')"},{"table_name":"sys_workflow_instance","tgname":"trg_audit_sys_workflow_instance_bi","definition":"CREATE TRIGGER trg_audit_sys_workflow_instance_bi BEFORE INSERT ON public.sys_workflow_instance FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('1', '1', '0')"},{"table_name":"sys_workflow_instance","tgname":"trg_audit_sys_workflow_instance_bu","definition":"CREATE TRIGGER trg_audit_sys_workflow_instance_bu BEFORE UPDATE ON public.sys_workflow_instance FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('0', '0', '1')"},{"table_name":"sys_workflow_message","tgname":"trg_audit_sys_workflow_message_bi","definition":"CREATE TRIGGER trg_audit_sys_workflow_message_bi BEFORE INSERT ON public.sys_workflow_message FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('1', '0', '0')"},{"table_name":"sys_workflow_message","tgname":"trg_audit_sys_workflow_message_bu","definition":"CREATE TRIGGER trg_audit_sys_workflow_message_bu BEFORE UPDATE ON public.sys_workflow_message FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('0', '0', '0')"},{"table_name":"sys_workflow_task","tgname":"trg_audit_sys_workflow_task_bi","definition":"CREATE TRIGGER trg_audit_sys_workflow_task_bi BEFORE INSERT ON public.sys_workflow_task FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('0', '1', '0')"},{"table_name":"sys_workflow_task","tgname":"trg_audit_sys_workflow_task_bu","definition":"CREATE TRIGGER trg_audit_sys_workflow_task_bu BEFORE UPDATE ON public.sys_workflow_task FOR EACH ROW EXECUTE FUNCTION sfjz_audit_stamp('0', '0', '1')"},{"table_name":"sys_workflow_task","tgname":"trg_workflow_task_notification_insert","definition":"CREATE TRIGGER trg_workflow_task_notification_insert AFTER INSERT ON public.sys_workflow_task FOR EACH ROW EXECUTE FUNCTION sfjz_task_notification_version()"},{"table_name":"sys_workflow_task","tgname":"trg_workflow_task_notification_update","definition":"CREATE TRIGGER trg_workflow_task_notification_update AFTER UPDATE ON public.sys_workflow_task FOR EACH ROW EXECUTE FUNCTION sfjz_task_notification_version()"}],"indexes":[{"tablename":"sf_cnnc_quality_plan_change","indexname":"idx_sf_cqpc_list","indexdef":"CREATE INDEX idx_sf_cqpc_list ON public.sf_cnnc_quality_plan_change USING btree (del_flag, change_id)"},{"tablename":"sf_cnnc_quality_plan_change","indexname":"idx_sf_cqpc_search","indexdef":"CREATE INDEX idx_sf_cqpc_search ON public.sf_cnnc_quality_plan_change USING btree (change_no, quality_plan_no, status, del_flag)"},{"tablename":"sf_cnnc_quality_plan_change","indexname":"idx_sf_cqpc_source","indexdef":"CREATE INDEX idx_sf_cqpc_source ON public.sf_cnnc_quality_plan_change USING btree (source_plan_id, del_flag)"},{"tablename":"sf_cnnc_quality_plan_change","indexname":"idx_sf_cqpc_workflow","indexdef":"CREATE INDEX idx_sf_cqpc_workflow ON public.sf_cnnc_quality_plan_change USING btree (workflow_instance_id, del_flag)"},{"tablename":"sf_cnnc_quality_plan_change","indexname":"sf_cnnc_quality_plan_change_pkey","indexdef":"CREATE UNIQUE INDEX sf_cnnc_quality_plan_change_pkey ON public.sf_cnnc_quality_plan_change USING btree (change_id)"},{"tablename":"sf_cnnc_quality_plan_change","indexname":"uk_sf_cqpc_change_no","indexdef":"CREATE UNIQUE INDEX uk_sf_cqpc_change_no ON public.sf_cnnc_quality_plan_change USING btree (change_no, del_flag)"},{"tablename":"sf_component_plan","indexname":"idx_scp_import_latest","indexdef":"CREATE INDEX idx_scp_import_latest ON public.sf_component_plan USING btree (imported_flag, create_time DESC, plan_id DESC)"},{"tablename":"sf_component_plan","indexname":"idx_sf_component_plan_month","indexdef":"CREATE INDEX idx_sf_component_plan_month ON public.sf_component_plan USING btree (plan_month, del_flag)"},{"tablename":"sf_component_plan","indexname":"idx_sf_cp_del_flag","indexdef":"CREATE INDEX idx_sf_cp_del_flag ON public.sf_component_plan USING btree (del_flag)"},{"tablename":"sf_component_plan","indexname":"sf_component_plan_pkey","indexdef":"CREATE UNIQUE INDEX sf_component_plan_pkey ON public.sf_component_plan USING btree (plan_id)"},{"tablename":"sf_component_plan_detail","indexname":"idx_sf_cpd_job","indexdef":"CREATE INDEX idx_sf_cpd_job ON public.sf_component_plan_detail USING btree (job_no)"},{"tablename":"sf_component_plan_detail","indexname":"idx_sf_cpd_plan_del","indexdef":"CREATE INDEX idx_sf_cpd_plan_del ON public.sf_component_plan_detail USING btree (plan_id, del_flag)"},{"tablename":"sf_component_plan_detail","indexname":"idx_sf_cpd_process_value","indexdef":"CREATE INDEX idx_sf_cpd_process_value ON public.sf_component_plan_detail USING btree (process_value)"},{"tablename":"sf_component_plan_detail","indexname":"idx_sf_cpd_work_area","indexdef":"CREATE INDEX idx_sf_cpd_work_area ON public.sf_component_plan_detail USING btree (work_area)"},{"tablename":"sf_component_plan_detail","indexname":"sf_component_plan_detail_pkey","indexdef":"CREATE UNIQUE INDEX sf_component_plan_detail_pkey ON public.sf_component_plan_detail USING btree (detail_id)"},{"tablename":"sf_component_plan_detail","indexname":"uk_sf_cpd_unique","indexdef":"CREATE UNIQUE INDEX uk_sf_cpd_unique ON public.sf_component_plan_detail USING btree (plan_id, job_no, ref_drawing_no, component_name, process_name, start_date, work_area, del_flag)"},{"tablename":"sf_dict_data","indexname":"idx_sf_dict_data_id_status_sort","indexdef":"CREATE INDEX idx_sf_dict_data_id_status_sort ON public.sf_dict_data USING btree (dict_id, status, dict_sort, dict_code)"},{"tablename":"sf_dict_data","indexname":"sf_dict_data_pkey","indexdef":"CREATE UNIQUE INDEX sf_dict_data_pkey ON public.sf_dict_data USING btree (dict_code)"},{"tablename":"sf_dict_data","indexname":"uk_sf_dict_data_type_value","indexdef":"CREATE UNIQUE INDEX uk_sf_dict_data_type_value ON public.sf_dict_data USING btree (dict_id, dict_value)"},{"tablename":"sf_dict_ref","indexname":"idx_sf_dict_ref_menu","indexdef":"CREATE INDEX idx_sf_dict_ref_menu ON public.sf_dict_ref USING btree (menu_id)"},{"tablename":"sf_dict_ref","indexname":"sf_dict_ref_pkey","indexdef":"CREATE UNIQUE INDEX sf_dict_ref_pkey ON public.sf_dict_ref USING btree (ref_id)"},{"tablename":"sf_dict_ref","indexname":"uk_sf_dict_ref_type_menu","indexdef":"CREATE UNIQUE INDEX uk_sf_dict_ref_type_menu ON public.sf_dict_ref USING btree (dict_id, menu_id)"},{"tablename":"sf_dict_type","indexname":"idx_sf_dict_type_type_status_menu","indexdef":"CREATE INDEX idx_sf_dict_type_type_status_menu ON public.sf_dict_type USING btree (dict_type, status, menu_id, dict_id)"},{"tablename":"sf_dict_type","indexname":"sf_dict_type_pkey","indexdef":"CREATE UNIQUE INDEX sf_dict_type_pkey ON public.sf_dict_type USING btree (dict_id)"},{"tablename":"sf_dict_type","indexname":"uk_sf_dict_type_type","indexdef":"CREATE UNIQUE INDEX uk_sf_dict_type_type ON public.sf_dict_type USING btree (dict_type, del_flag)"},{"tablename":"sf_dispatch_import_log","indexname":"idx_sfdil_cycle_title","indexdef":"CREATE INDEX idx_sfdil_cycle_title ON public.sf_dispatch_import_log USING btree (plan_cycle, meeting_title)"},{"tablename":"sf_dispatch_import_log","indexname":"idx_sfdil_plan","indexdef":"CREATE INDEX idx_sfdil_plan ON public.sf_dispatch_import_log USING btree (plan_id)"},{"tablename":"sf_dispatch_import_log","indexname":"sf_dispatch_import_log_pkey","indexdef":"CREATE UNIQUE INDEX sf_dispatch_import_log_pkey ON public.sf_dispatch_import_log USING btree (log_id)"},{"tablename":"sf_dispatch_import_log_error","indexname":"idx_sfdile_log","indexdef":"CREATE INDEX idx_sfdile_log ON public.sf_dispatch_import_log_error USING btree (log_id)"},{"tablename":"sf_dispatch_import_log_error","indexname":"sf_dispatch_import_log_error_pkey","indexdef":"CREATE UNIQUE INDEX sf_dispatch_import_log_error_pkey ON public.sf_dispatch_import_log_error USING btree (error_id)"},{"tablename":"sf_dispatch_plan","indexname":"idx_sdp_cycle_title","indexdef":"CREATE INDEX idx_sdp_cycle_title ON public.sf_dispatch_plan USING btree (plan_cycle, meeting_title)"},{"tablename":"sf_dispatch_plan","indexname":"idx_sdp_del_flag","indexdef":"CREATE INDEX idx_sdp_del_flag ON public.sf_dispatch_plan USING btree (del_flag)"},{"tablename":"sf_dispatch_plan","indexname":"idx_sdp_import_latest","indexdef":"CREATE INDEX idx_sdp_import_latest ON public.sf_dispatch_plan USING btree (imported_flag, create_time DESC, plan_id DESC)"},{"tablename":"sf_dispatch_plan","indexname":"sf_dispatch_plan_pkey","indexdef":"CREATE UNIQUE INDEX sf_dispatch_plan_pkey ON public.sf_dispatch_plan USING btree (plan_id)"},{"tablename":"sf_dispatch_plan_detail","indexname":"idx_process_name","indexdef":"CREATE INDEX idx_process_name ON public.sf_dispatch_plan_detail USING btree (process_name)"},{"tablename":"sf_dispatch_plan_detail","indexname":"idx_sdpd_del","indexdef":"CREATE INDEX idx_sdpd_del ON public.sf_dispatch_plan_detail USING btree (plan_id, del_flag)"},{"tablename":"sf_dispatch_plan_detail","indexname":"idx_sdpd_job","indexdef":"CREATE INDEX idx_sdpd_job ON public.sf_dispatch_plan_detail USING btree (job_no)"},{"tablename":"sf_dispatch_plan_detail","indexname":"idx_sf_dispatch_plan_detail_process_value","indexdef":"CREATE INDEX idx_sf_dispatch_plan_detail_process_value ON public.sf_dispatch_plan_detail USING btree (process_value)"},{"tablename":"sf_dispatch_plan_detail","indexname":"sf_dispatch_plan_detail_pkey","indexdef":"CREATE UNIQUE INDEX sf_dispatch_plan_detail_pkey ON public.sf_dispatch_plan_detail USING btree (detail_id)"},{"tablename":"sf_document_archive_attachment","indexname":"idx_sf_daa_package","indexdef":"CREATE INDEX idx_sf_daa_package ON public.sf_document_archive_attachment USING btree (package_id, del_flag, attachment_category, attachment_id)"},{"tablename":"sf_document_archive_attachment","indexname":"idx_sf_daa_point","indexdef":"CREATE INDEX idx_sf_daa_point ON public.sf_document_archive_attachment USING btree (point_id, del_flag, attachment_id)"},{"tablename":"sf_document_archive_attachment","indexname":"idx_sf_daa_uploaded","indexdef":"CREATE INDEX idx_sf_daa_uploaded ON public.sf_document_archive_attachment USING btree (del_flag, uploaded_time, attachment_id)"},{"tablename":"sf_document_archive_attachment","indexname":"idx_sf_daa_uploader","indexdef":"CREATE INDEX idx_sf_daa_uploader ON public.sf_document_archive_attachment USING btree (uploaded_by_id, del_flag, uploaded_time)"},{"tablename":"sf_document_archive_attachment","indexname":"sf_document_archive_attachment_pkey","indexdef":"CREATE UNIQUE INDEX sf_document_archive_attachment_pkey ON public.sf_document_archive_attachment USING btree (attachment_id)"},{"tablename":"sf_document_archive_attachment","indexname":"uk_sf_daa_storage","indexdef":"CREATE UNIQUE INDEX uk_sf_daa_storage ON public.sf_document_archive_attachment USING btree (storage_name, del_flag)"},{"tablename":"sf_document_archive_package","indexname":"idx_sf_dap_created","indexdef":"CREATE INDEX idx_sf_dap_created ON public.sf_document_archive_package USING btree (del_flag, create_time, package_id)"},{"tablename":"sf_document_archive_package","indexname":"idx_sf_dap_list","indexdef":"CREATE INDEX idx_sf_dap_list ON public.sf_document_archive_package USING btree (del_flag, project_type, equipment_type, create_time, package_id)"},{"tablename":"sf_document_archive_package","indexname":"idx_sf_dap_project","indexdef":"CREATE INDEX idx_sf_dap_project ON public.sf_document_archive_package USING btree (del_flag, project_name, package_id)"},{"tablename":"sf_document_archive_package","indexname":"idx_sf_dap_status","indexdef":"CREATE INDEX idx_sf_dap_status ON public.sf_document_archive_package USING btree (del_flag, status, package_id)"},{"tablename":"sf_document_archive_package","indexname":"sf_document_archive_package_pkey","indexdef":"CREATE UNIQUE INDEX sf_document_archive_package_pkey ON public.sf_document_archive_package USING btree (package_id)"},{"tablename":"sf_document_archive_package","indexname":"uk_sf_dap_internal_plan","indexdef":"CREATE UNIQUE INDEX uk_sf_dap_internal_plan ON public.sf_document_archive_package USING btree (internal_plan_id, del_flag)"},{"tablename":"sf_document_archive_package","indexname":"uk_sf_dap_job","indexdef":"CREATE UNIQUE INDEX uk_sf_dap_job ON public.sf_document_archive_package USING btree (job_no, del_flag)"},{"tablename":"sf_document_archive_point","indexname":"idx_sf_dap_point_package","indexdef":"CREATE INDEX idx_sf_dap_point_package ON public.sf_document_archive_point USING btree (package_id, del_flag, sort_order, point_id)"},{"tablename":"sf_document_archive_point","indexname":"idx_sf_dap_point_source","indexdef":"CREATE INDEX idx_sf_dap_point_source ON public.sf_document_archive_point USING btree (internal_plan_id, del_flag, point_id)"},{"tablename":"sf_document_archive_point","indexname":"idx_sf_dap_point_status","indexdef":"CREATE INDEX idx_sf_dap_point_status ON public.sf_document_archive_point USING btree (package_id, del_flag, status, point_id)"},{"tablename":"sf_document_archive_point","indexname":"sf_document_archive_point_pkey","indexdef":"CREATE UNIQUE INDEX sf_document_archive_point_pkey ON public.sf_document_archive_point USING btree (point_id)"},{"tablename":"sf_dqt_upload_record","indexname":"idx_sf_dqt_upload_status","indexdef":"CREATE INDEX idx_sf_dqt_upload_status ON public.sf_dqt_upload_record USING btree (del_flag, process_status, upload_id)"},{"tablename":"sf_dqt_upload_record","indexname":"idx_sf_dqt_upload_uploader","indexdef":"CREATE INDEX idx_sf_dqt_upload_uploader ON public.sf_dqt_upload_record USING btree (uploader_user_id, process_status, del_flag)"},{"tablename":"sf_dqt_upload_record","indexname":"sf_dqt_upload_record_pkey","indexdef":"CREATE UNIQUE INDEX sf_dqt_upload_record_pkey ON public.sf_dqt_upload_record USING btree (upload_id)"},{"tablename":"sf_internal_witness_plan","indexname":"idx_iwp_batch_active","indexdef":"CREATE INDEX idx_iwp_batch_active ON public.sf_internal_witness_plan USING btree (batch_id, del_flag)"},{"tablename":"sf_internal_witness_plan","indexname":"idx_sf_iwp_capacity","indexdef":"CREATE INDEX idx_sf_iwp_capacity ON public.sf_internal_witness_plan USING btree (del_flag, capacity_mw, plan_id)"},{"tablename":"sf_internal_witness_plan","indexname":"idx_sf_iwp_job","indexdef":"CREATE INDEX idx_sf_iwp_job ON public.sf_internal_witness_plan USING btree (del_flag, job_no)"},{"tablename":"sf_internal_witness_plan","indexname":"idx_sf_iwp_list","indexdef":"CREATE INDEX idx_sf_iwp_list ON public.sf_internal_witness_plan USING btree (del_flag, plan_status, source_type, planned_witness_date, plan_id)"},{"tablename":"sf_internal_witness_plan","indexname":"idx_sf_iwp_owner","indexdef":"CREATE INDEX idx_sf_iwp_owner ON public.sf_internal_witness_plan USING btree (owner_user_id, del_flag)"},{"tablename":"sf_internal_witness_plan","indexname":"idx_sf_iwp_source","indexdef":"CREATE INDEX idx_sf_iwp_source ON public.sf_internal_witness_plan USING btree (source_type, source_plan_id, source_detail_id)"},{"tablename":"sf_internal_witness_plan","indexname":"idx_sf_iwp_template","indexdef":"CREATE INDEX idx_sf_iwp_template ON public.sf_internal_witness_plan USING btree (template_id)"},{"tablename":"sf_internal_witness_plan","indexname":"idx_sf_iwp_template_relation_value","indexdef":"CREATE INDEX idx_sf_iwp_template_relation_value ON public.sf_internal_witness_plan USING btree (del_flag, work_area_value, component_name, plan_process_value, witness_point_value)"},{"tablename":"sf_internal_witness_plan","indexname":"idx_sf_iwp_workflow","indexdef":"CREATE INDEX idx_sf_iwp_workflow ON public.sf_internal_witness_plan USING btree (workflow_instance_id, del_flag)"},{"tablename":"sf_internal_witness_plan","indexname":"sf_internal_witness_plan_pkey","indexdef":"CREATE UNIQUE INDEX sf_internal_witness_plan_pkey ON public.sf_internal_witness_plan USING btree (plan_id)"},{"tablename":"sf_internal_witness_plan","indexname":"uk_sf_iwp_active_key","indexdef":"CREATE UNIQUE INDEX uk_sf_iwp_active_key ON public.sf_internal_witness_plan USING btree (active_key)"},{"tablename":"sf_kb_attachment","indexname":"idx_sf_kb_attachment_current","indexdef":"CREATE INDEX idx_sf_kb_attachment_current ON public.sf_kb_attachment USING btree (document_id, bind_status, del_flag)"},{"tablename":"sf_kb_attachment","indexname":"idx_sf_kb_attachment_temp","indexdef":"CREATE INDEX idx_sf_kb_attachment_temp ON public.sf_kb_attachment USING btree (bind_status, del_flag, create_time)"},{"tablename":"sf_kb_attachment","indexname":"idx_sf_kb_attachment_uploader","indexdef":"CREATE INDEX idx_sf_kb_attachment_uploader ON public.sf_kb_attachment USING btree (uploaded_by_id, bind_status, del_flag)"},{"tablename":"sf_kb_attachment","indexname":"sf_kb_attachment_pkey","indexdef":"CREATE UNIQUE INDEX sf_kb_attachment_pkey ON public.sf_kb_attachment USING btree (attachment_id)"},{"tablename":"sf_kb_attachment","indexname":"uk_sf_kb_attachment_storage","indexdef":"CREATE UNIQUE INDEX uk_sf_kb_attachment_storage ON public.sf_kb_attachment USING btree (storage_name)"},{"tablename":"sf_kb_attachment_access_audit","indexname":"idx_sf_kb_access_attachment","indexdef":"CREATE INDEX idx_sf_kb_access_attachment ON public.sf_kb_attachment_access_audit USING btree (attachment_id, operate_time)"},{"tablename":"sf_kb_attachment_access_audit","indexname":"idx_sf_kb_access_document","indexdef":"CREATE INDEX idx_sf_kb_access_document ON public.sf_kb_attachment_access_audit USING btree (document_id, operate_time)"},{"tablename":"sf_kb_attachment_access_audit","indexname":"idx_sf_kb_access_operator","indexdef":"CREATE INDEX idx_sf_kb_access_operator ON public.sf_kb_attachment_access_audit USING btree (operator_id, operate_time)"},{"tablename":"sf_kb_attachment_access_audit","indexname":"sf_kb_attachment_access_audit_pkey","indexdef":"CREATE UNIQUE INDEX sf_kb_attachment_access_audit_pkey ON public.sf_kb_attachment_access_audit USING btree (audit_id)"},{"tablename":"sf_kb_document","indexname":"idx_kb_witness_lookup","indexdef":"CREATE INDEX idx_kb_witness_lookup ON public.sf_kb_document USING btree (del_flag, plan_process, witness_point, product_type)"},{"tablename":"sf_kb_document","indexname":"idx_sf_kb_document_hot","indexdef":"CREATE INDEX idx_sf_kb_document_hot ON public.sf_kb_document USING btree (del_flag, view_count, document_id)"},{"tablename":"sf_kb_document","indexname":"idx_sf_kb_document_product","indexdef":"CREATE INDEX idx_sf_kb_document_product ON public.sf_kb_document USING btree (product_type, del_flag)"},{"tablename":"sf_kb_document","indexname":"idx_sf_kb_document_publish","indexdef":"CREATE INDEX idx_sf_kb_document_publish ON public.sf_kb_document USING btree (del_flag, publish_date, document_id)"},{"tablename":"sf_kb_document","indexname":"idx_sf_kb_document_rca","indexdef":"CREATE INDEX idx_sf_kb_document_rca ON public.sf_kb_document USING btree (rca_report_id, del_flag)"},{"tablename":"sf_kb_document","indexname":"idx_sf_kb_document_type","indexdef":"CREATE INDEX idx_sf_kb_document_type ON public.sf_kb_document USING btree (document_type_value, del_flag)"},{"tablename":"sf_kb_document","indexname":"idx_sf_kb_document_updated","indexdef":"CREATE INDEX idx_sf_kb_document_updated ON public.sf_kb_document USING btree (del_flag, update_time, document_id)"},{"tablename":"sf_kb_document","indexname":"sf_kb_document_pkey","indexdef":"CREATE UNIQUE INDEX sf_kb_document_pkey ON public.sf_kb_document USING btree (document_id)"},{"tablename":"sf_kb_document","indexname":"uk_sf_kb_document_no","indexdef":"CREATE UNIQUE INDEX uk_sf_kb_document_no ON public.sf_kb_document USING btree (document_no, del_flag)"},{"tablename":"sf_kb_document_revision","indexname":"idx_sf_kb_revision_time","indexdef":"CREATE INDEX idx_sf_kb_revision_time ON public.sf_kb_document_revision USING btree (document_id, create_time)"},{"tablename":"sf_kb_document_revision","indexname":"sf_kb_document_revision_pkey","indexdef":"CREATE UNIQUE INDEX sf_kb_document_revision_pkey ON public.sf_kb_document_revision USING btree (revision_id)"},{"tablename":"sf_kb_document_revision","indexname":"uk_sf_kb_revision_document_no","indexdef":"CREATE UNIQUE INDEX uk_sf_kb_revision_document_no ON public.sf_kb_document_revision USING btree (document_id, revision_no)"},{"tablename":"sf_kb_document_tag","indexname":"idx_sf_kb_tag_document","indexdef":"CREATE INDEX idx_sf_kb_tag_document ON public.sf_kb_document_tag USING btree (document_id, del_flag, tag_id)"},{"tablename":"sf_kb_document_tag","indexname":"idx_sf_kb_tag_name","indexdef":"CREATE INDEX idx_sf_kb_tag_name ON public.sf_kb_document_tag USING btree (tag_name, del_flag, document_id)"},{"tablename":"sf_kb_document_tag","indexname":"sf_kb_document_tag_pkey","indexdef":"CREATE UNIQUE INDEX sf_kb_document_tag_pkey ON public.sf_kb_document_tag USING btree (tag_id)"},{"tablename":"sf_kb_migration_state","indexname":"sf_kb_migration_state_pkey","indexdef":"CREATE UNIQUE INDEX sf_kb_migration_state_pkey ON public.sf_kb_migration_state USING btree (migration_key)"},{"tablename":"sf_kb_search_daily","indexname":"sf_kb_search_daily_pkey","indexdef":"CREATE UNIQUE INDEX sf_kb_search_daily_pkey ON public.sf_kb_search_daily USING btree (stat_date, keyword)"},{"tablename":"sf_monthly_report","indexname":"sf_monthly_report_pkey","indexdef":"CREATE UNIQUE INDEX sf_monthly_report_pkey ON public.sf_monthly_report USING btree (report_id)"},{"tablename":"sf_monthly_report","indexname":"uk_sf_monthly_report_period","indexdef":"CREATE UNIQUE INDEX uk_sf_monthly_report_period ON public.sf_monthly_report USING btree (report_year, report_month, del_flag)"},{"tablename":"sf_monthly_report_staff","indexname":"idx_sf_monthly_report_staff_report","indexdef":"CREATE INDEX idx_sf_monthly_report_staff_report ON public.sf_monthly_report_staff USING btree (report_id, del_flag)"},{"tablename":"sf_monthly_report_staff","indexname":"sf_monthly_report_staff_pkey","indexdef":"CREATE UNIQUE INDEX sf_monthly_report_staff_pkey ON public.sf_monthly_report_staff USING btree (staff_id)"},{"tablename":"sf_nuclear_quality_plan","indexname":"idx_nqp_latest","indexdef":"CREATE INDEX idx_nqp_latest ON public.sf_nuclear_quality_plan USING btree (del_flag, next_plan_id, plan_id)"},{"tablename":"sf_nuclear_quality_plan","indexname":"idx_sf_nqp_list","indexdef":"CREATE INDEX idx_sf_nqp_list ON public.sf_nuclear_quality_plan USING btree (del_flag, plan_id)"},{"tablename":"sf_nuclear_quality_plan","indexname":"idx_sf_nqp_no","indexdef":"CREATE INDEX idx_sf_nqp_no ON public.sf_nuclear_quality_plan USING btree (plan_no)"},{"tablename":"sf_nuclear_quality_plan","indexname":"idx_sf_nqp_status","indexdef":"CREATE INDEX idx_sf_nqp_status ON public.sf_nuclear_quality_plan USING btree (status, del_flag)"},{"tablename":"sf_nuclear_quality_plan","indexname":"idx_sf_nqp_unique_lookup","indexdef":"CREATE INDEX idx_sf_nqp_unique_lookup ON public.sf_nuclear_quality_plan USING btree (project_name, plan_no, revision, del_flag)"},{"tablename":"sf_nuclear_quality_plan","indexname":"idx_sf_nqp_update","indexdef":"CREATE INDEX idx_sf_nqp_update ON public.sf_nuclear_quality_plan USING btree (update_time, plan_id)"},{"tablename":"sf_nuclear_quality_plan","indexname":"idx_sf_nqp_workflow_instance","indexdef":"CREATE INDEX idx_sf_nqp_workflow_instance ON public.sf_nuclear_quality_plan USING btree (workflow_instance_id, del_flag)"},{"tablename":"sf_nuclear_quality_plan","indexname":"sf_nuclear_quality_plan_pkey","indexdef":"CREATE UNIQUE INDEX sf_nuclear_quality_plan_pkey ON public.sf_nuclear_quality_plan USING btree (plan_id)"},{"tablename":"sf_nuclear_quality_plan","indexname":"uk_nqp_next","indexdef":"CREATE UNIQUE INDEX uk_nqp_next ON public.sf_nuclear_quality_plan USING btree (next_plan_id)"},{"tablename":"sf_nuclear_quality_plan","indexname":"uk_nqp_previous","indexdef":"CREATE UNIQUE INDEX uk_nqp_previous ON public.sf_nuclear_quality_plan USING btree (previous_plan_id)"},{"tablename":"sf_nuclear_quality_plan","indexname":"uk_nqp_revision","indexdef":"CREATE UNIQUE INDEX uk_nqp_revision ON public.sf_nuclear_quality_plan USING btree (version_root_id, revision)"},{"tablename":"sf_nuclear_quality_plan_edit_record","indexname":"idx_nqp_edit_history","indexdef":"CREATE INDEX idx_nqp_edit_history ON public.sf_nuclear_quality_plan_edit_record USING btree (plan_id, del_flag, record_id)"},{"tablename":"sf_nuclear_quality_plan_edit_record","indexname":"sf_nuclear_quality_plan_edit_record_pkey","indexdef":"CREATE UNIQUE INDEX sf_nuclear_quality_plan_edit_record_pkey ON public.sf_nuclear_quality_plan_edit_record USING btree (record_id)"},{"tablename":"sf_quality_monitor_release","indexname":"idx_qmr_project","indexdef":"CREATE INDEX idx_qmr_project ON public.sf_quality_monitor_release USING btree (project_name)"},{"tablename":"sf_quality_monitor_release","indexname":"idx_qmr_status","indexdef":"CREATE INDEX idx_qmr_status ON public.sf_quality_monitor_release USING btree (status)"},{"tablename":"sf_quality_monitor_release","indexname":"idx_qmr_supervision_agreement","indexdef":"CREATE INDEX idx_qmr_supervision_agreement ON public.sf_quality_monitor_release USING btree (supervision_agreement_id) WHERE (((del_flag)::text = '0'::text) AND (supervision_agreement_id IS NOT NULL))"},{"tablename":"sf_quality_monitor_release","indexname":"idx_qmr_workflow_instance","indexdef":"CREATE INDEX idx_qmr_workflow_instance ON public.sf_quality_monitor_release USING btree (workflow_instance_id)"},{"tablename":"sf_quality_monitor_release","indexname":"sf_quality_monitor_release_pkey","indexdef":"CREATE UNIQUE INDEX sf_quality_monitor_release_pkey ON public.sf_quality_monitor_release USING btree (release_id)"},{"tablename":"sf_quality_monitor_release","indexname":"uk_quality_monitor_release_no","indexdef":"CREATE UNIQUE INDEX uk_quality_monitor_release_no ON public.sf_quality_monitor_release USING btree (release_no, del_flag)"},{"tablename":"sf_rca_report","indexname":"idx_rca_compile_date","indexdef":"CREATE INDEX idx_rca_compile_date ON public.sf_rca_report USING btree (compile_date)"},{"tablename":"sf_rca_report","indexname":"idx_rca_compiler","indexdef":"CREATE INDEX idx_rca_compiler ON public.sf_rca_report USING btree (compiler_user_id)"},{"tablename":"sf_rca_report","indexname":"idx_rca_project","indexdef":"CREATE INDEX idx_rca_project ON public.sf_rca_report USING btree (project_name)"},{"tablename":"sf_rca_report","indexname":"idx_rca_source_plan","indexdef":"CREATE INDEX idx_rca_source_plan ON public.sf_rca_report USING btree (source_plan_id)"},{"tablename":"sf_rca_report","indexname":"idx_rca_status_stage","indexdef":"CREATE INDEX idx_rca_status_stage ON public.sf_rca_report USING btree (status, stage)"},{"tablename":"sf_rca_report","indexname":"idx_rca_work_contact","indexdef":"CREATE INDEX idx_rca_work_contact ON public.sf_rca_report USING btree (work_contact_id)"},{"tablename":"sf_rca_report","indexname":"idx_rca_workflow_instance","indexdef":"CREATE INDEX idx_rca_workflow_instance ON public.sf_rca_report USING btree (workflow_instance_id)"},{"tablename":"sf_rca_report","indexname":"sf_rca_report_pkey","indexdef":"CREATE UNIQUE INDEX sf_rca_report_pkey ON public.sf_rca_report USING btree (report_id)"},{"tablename":"sf_rca_report","indexname":"uk_rca_report_no","indexdef":"CREATE UNIQUE INDEX uk_rca_report_no ON public.sf_rca_report USING btree (report_no, del_flag)"},{"tablename":"sf_supervision_agreement","indexname":"idx_sf_sa_agreement_status","indexdef":"CREATE INDEX idx_sf_sa_agreement_status ON public.sf_supervision_agreement USING btree (agreement_status)"},{"tablename":"sf_supervision_agreement","indexname":"idx_sf_sa_del_flag","indexdef":"CREATE INDEX idx_sf_sa_del_flag ON public.sf_supervision_agreement USING btree (del_flag)"},{"tablename":"sf_supervision_agreement","indexname":"idx_sf_sa_project_name","indexdef":"CREATE INDEX idx_sf_sa_project_name ON public.sf_supervision_agreement USING btree (project_name)"},{"tablename":"sf_supervision_agreement","indexname":"idx_sf_sa_supervisor_party","indexdef":"CREATE INDEX idx_sf_sa_supervisor_party ON public.sf_supervision_agreement USING btree (supervisor_party)"},{"tablename":"sf_supervision_agreement","indexname":"sf_supervision_agreement_pkey","indexdef":"CREATE UNIQUE INDEX sf_supervision_agreement_pkey ON public.sf_supervision_agreement USING btree (agreement_id)"},{"tablename":"sf_supervision_agreement","indexname":"uk_sf_sa_job_del_flag","indexdef":"CREATE UNIQUE INDEX uk_sf_sa_job_del_flag ON public.sf_supervision_agreement USING btree (factory_job_no_capacity, del_flag)"},{"tablename":"sf_supplier_witness_plan","indexname":"idx_sf_swp_current_notice","indexdef":"CREATE INDEX idx_sf_swp_current_notice ON public.sf_supplier_witness_plan USING btree (current_notice_id)"},{"tablename":"sf_supplier_witness_plan","indexname":"idx_sf_swp_job","indexdef":"CREATE INDEX idx_sf_swp_job ON public.sf_supplier_witness_plan USING btree (del_flag, job_no)"},{"tablename":"sf_supplier_witness_plan","indexname":"idx_sf_swp_status_date","indexdef":"CREATE INDEX idx_sf_swp_status_date ON public.sf_supplier_witness_plan USING btree (del_flag, plan_status, planned_witness_date)"},{"tablename":"sf_supplier_witness_plan","indexname":"idx_sf_swp_supplier","indexdef":"CREATE INDEX idx_sf_swp_supplier ON public.sf_supplier_witness_plan USING btree (del_flag, supplier_name)"},{"tablename":"sf_supplier_witness_plan","indexname":"sf_supplier_witness_plan_pkey","indexdef":"CREATE UNIQUE INDEX sf_supplier_witness_plan_pkey ON public.sf_supplier_witness_plan USING btree (plan_id)"},{"tablename":"sf_supplier_witness_plan","indexname":"uk_sf_swp_active_key","indexdef":"CREATE UNIQUE INDEX uk_sf_swp_active_key ON public.sf_supplier_witness_plan USING btree (active_key)"},{"tablename":"sf_supplier_witness_plan_log","indexname":"idx_sf_swp_log_notice","indexdef":"CREATE INDEX idx_sf_swp_log_notice ON public.sf_supplier_witness_plan_log USING btree (notice_id)"},{"tablename":"sf_supplier_witness_plan_log","indexname":"idx_sf_swp_log_plan","indexdef":"CREATE INDEX idx_sf_swp_log_plan ON public.sf_supplier_witness_plan_log USING btree (plan_id, log_id)"},{"tablename":"sf_supplier_witness_plan_log","indexname":"sf_supplier_witness_plan_log_pkey","indexdef":"CREATE UNIQUE INDEX sf_supplier_witness_plan_log_pkey ON public.sf_supplier_witness_plan_log USING btree (log_id)"},{"tablename":"sf_witness_notice","indexname":"idx_sf_notice_internal_plan","indexdef":"CREATE INDEX idx_sf_notice_internal_plan ON public.sf_witness_notice USING btree (internal_plan_id, del_flag)"},{"tablename":"sf_witness_notice","indexname":"idx_sf_notice_supplier_plan","indexdef":"CREATE INDEX idx_sf_notice_supplier_plan ON public.sf_witness_notice USING btree (supplier_plan_id, del_flag, status)"},{"tablename":"sf_witness_notice","indexname":"idx_sf_witness_notice_internal_plan","indexdef":"CREATE INDEX idx_sf_witness_notice_internal_plan ON public.sf_witness_notice USING btree (internal_plan_id)"},{"tablename":"sf_witness_notice","indexname":"idx_sf_witness_notice_job_component","indexdef":"CREATE INDEX idx_sf_witness_notice_job_component ON public.sf_witness_notice USING btree (job_no, component_name)"},{"tablename":"sf_witness_notice","indexname":"idx_sf_witness_notice_list","indexdef":"CREATE INDEX idx_sf_witness_notice_list ON public.sf_witness_notice USING btree (del_flag, status, stage, notice_id)"},{"tablename":"sf_witness_notice","indexname":"idx_sf_witness_notice_no","indexdef":"CREATE INDEX idx_sf_witness_notice_no ON public.sf_witness_notice USING btree (notice_no)"},{"tablename":"sf_witness_notice","indexname":"idx_sf_witness_notice_workflow","indexdef":"CREATE INDEX idx_sf_witness_notice_workflow ON public.sf_witness_notice USING btree (workflow_instance_id)"},{"tablename":"sf_witness_notice","indexname":"idx_wn_batch_active","indexdef":"CREATE INDEX idx_wn_batch_active ON public.sf_witness_notice USING btree (batch_id, del_flag)"},{"tablename":"sf_witness_notice","indexname":"idx_wn_internal_latest_audit","indexdef":"CREATE INDEX idx_wn_internal_latest_audit ON public.sf_witness_notice USING btree (internal_plan_id, notice_id DESC) WHERE (((del_flag)::text = '0'::text) AND (supplier_plan_id IS NULL))"},{"tablename":"sf_witness_notice","indexname":"sf_witness_notice_pkey","indexdef":"CREATE UNIQUE INDEX sf_witness_notice_pkey ON public.sf_witness_notice USING btree (notice_id)"},{"tablename":"sf_witness_notice","indexname":"uk_sf_witness_notice_active_key","indexdef":"CREATE UNIQUE INDEX uk_sf_witness_notice_active_key ON public.sf_witness_notice USING btree (active_key)"},{"tablename":"sf_witness_notice","indexname":"uk_wn_batch_plan_active","indexdef":"CREATE UNIQUE INDEX uk_wn_batch_plan_active ON public.sf_witness_notice USING btree (batch_id, internal_plan_id, del_flag)"},{"tablename":"sf_witness_point_template","indexname":"idx_sf_witness_point_template_plan_process","indexdef":"CREATE INDEX idx_sf_witness_point_template_plan_process ON public.sf_witness_point_template USING btree (plan_process_value)"},{"tablename":"sf_witness_point_template","indexname":"idx_sf_wpt_create_user_id","indexdef":"CREATE INDEX idx_sf_wpt_create_user_id ON public.sf_witness_point_template USING btree (create_user_id)"},{"tablename":"sf_witness_point_template","indexname":"idx_sf_wpt_query","indexdef":"CREATE INDEX idx_sf_wpt_query ON public.sf_witness_point_template USING btree (product_type, work_area_value, component_name, witness_point_value, is_nuclear)"},{"tablename":"sf_witness_point_template","indexname":"idx_sf_wpt_relation_value","indexdef":"CREATE INDEX idx_sf_wpt_relation_value ON public.sf_witness_point_template USING btree (work_area_value, component_name, plan_process_value, witness_point_value)"},{"tablename":"sf_witness_point_template","indexname":"idx_sf_wpt_selector","indexdef":"CREATE INDEX idx_sf_wpt_selector ON public.sf_witness_point_template USING btree (work_area_value, component_name, plan_process_value, template_id)"},{"tablename":"sf_witness_point_template","indexname":"sf_witness_point_template_pkey","indexdef":"CREATE UNIQUE INDEX sf_witness_point_template_pkey ON public.sf_witness_point_template USING btree (template_id)"},{"tablename":"sf_witness_point_template","indexname":"uk_sf_wpt_match","indexdef":"CREATE UNIQUE INDEX uk_sf_wpt_match ON public.sf_witness_point_template USING btree (product_type, is_nuclear, work_area_value, component_name, witness_point_value, plan_process_value, del_flag)"},{"tablename":"sf_work_area_staff","indexname":"idx_sf_was_create_user_id","indexdef":"CREATE INDEX idx_sf_was_create_user_id ON public.sf_work_area_staff USING btree (create_user_id)"},{"tablename":"sf_work_area_staff","indexname":"idx_sf_work_area_staff_sort","indexdef":"CREATE INDEX idx_sf_work_area_staff_sort ON public.sf_work_area_staff USING btree (sort_order, config_id)"},{"tablename":"sf_work_area_staff","indexname":"idx_sf_work_area_staff_status","indexdef":"CREATE INDEX idx_sf_work_area_staff_status ON public.sf_work_area_staff USING btree (status)"},{"tablename":"sf_work_area_staff","indexname":"sf_work_area_staff_pkey","indexdef":"CREATE UNIQUE INDEX sf_work_area_staff_pkey ON public.sf_work_area_staff USING btree (config_id)"},{"tablename":"sf_work_area_staff","indexname":"uk_sf_work_area_staff_area","indexdef":"CREATE UNIQUE INDEX uk_sf_work_area_staff_area ON public.sf_work_area_staff USING btree (work_area, del_flag)"},{"tablename":"sf_work_area_staff_user","indexname":"sf_work_area_staff_user_pkey","indexdef":"CREATE UNIQUE INDEX sf_work_area_staff_user_pkey ON public.sf_work_area_staff_user USING btree (rel_id)"},{"tablename":"sf_work_area_staff_user","indexname":"uk_sf_work_area_staff_user","indexdef":"CREATE UNIQUE INDEX uk_sf_work_area_staff_user ON public.sf_work_area_staff_user USING btree (config_id, user_id)"},{"tablename":"sf_work_contact","indexname":"idx_sf_work_contact_internal_plan","indexdef":"CREATE INDEX idx_sf_work_contact_internal_plan ON public.sf_work_contact USING btree (internal_plan_id, del_flag, contact_id)"},{"tablename":"sf_work_contact","indexname":"idx_sf_work_contact_list","indexdef":"CREATE INDEX idx_sf_work_contact_list ON public.sf_work_contact USING btree (del_flag, contact_id)"},{"tablename":"sf_work_contact","indexname":"idx_sf_work_contact_project","indexdef":"CREATE INDEX idx_sf_work_contact_project ON public.sf_work_contact USING btree (del_flag, contact_scope, job_no, project_name)"},{"tablename":"sf_work_contact","indexname":"sf_work_contact_pkey","indexdef":"CREATE UNIQUE INDEX sf_work_contact_pkey ON public.sf_work_contact USING btree (contact_id)"},{"tablename":"sf_work_contact","indexname":"uk_sf_work_contact_no","indexdef":"CREATE UNIQUE INDEX uk_sf_work_contact_no ON public.sf_work_contact USING btree (contact_no, del_flag)"},{"tablename":"sf_work_contact_attachment_receipt","indexname":"idx_work_contact_attachment_receipt_file","indexdef":"CREATE INDEX idx_work_contact_attachment_receipt_file ON public.sf_work_contact_attachment_receipt USING btree (\"left\"((file_name)::text, 191))"},{"tablename":"sf_work_contact_attachment_receipt","indexname":"idx_work_contact_attachment_receipt_owner","indexdef":"CREATE INDEX idx_work_contact_attachment_receipt_owner ON public.sf_work_contact_attachment_receipt USING btree (uploader_user_id, del_flag)"},{"tablename":"sf_work_contact_attachment_receipt","indexname":"sf_work_contact_attachment_receipt_pkey","indexdef":"CREATE UNIQUE INDEX sf_work_contact_attachment_receipt_pkey ON public.sf_work_contact_attachment_receipt USING btree (receipt_id)"},{"tablename":"sf_work_contact_dqt_source","indexname":"idx_sf_work_contact_dqt_contact","indexdef":"CREATE INDEX idx_sf_work_contact_dqt_contact ON public.sf_work_contact_dqt_source USING btree (contact_id, del_flag)"},{"tablename":"sf_work_contact_dqt_source","indexname":"idx_sf_work_contact_dqt_upload","indexdef":"CREATE INDEX idx_sf_work_contact_dqt_upload ON public.sf_work_contact_dqt_source USING btree (upload_id, del_flag)"},{"tablename":"sf_work_contact_dqt_source","indexname":"sf_work_contact_dqt_source_pkey","indexdef":"CREATE UNIQUE INDEX sf_work_contact_dqt_source_pkey ON public.sf_work_contact_dqt_source USING btree (relation_id)"},{"tablename":"sf_work_contact_dqt_source","indexname":"uk_sf_work_contact_dqt_active_upload","indexdef":"CREATE UNIQUE INDEX uk_sf_work_contact_dqt_active_upload ON public.sf_work_contact_dqt_source USING btree (active_upload_id)"},{"tablename":"sys_workflow_config","indexname":"idx_sys_workflow_config_form_status","indexdef":"CREATE INDEX idx_sys_workflow_config_form_status ON public.sys_workflow_config USING btree (form_type, status, del_flag)"},{"tablename":"sys_workflow_config","indexname":"sys_workflow_config_pkey","indexdef":"CREATE UNIQUE INDEX sys_workflow_config_pkey ON public.sys_workflow_config USING btree (config_id)"},{"tablename":"sys_workflow_config","indexname":"uk_sys_workflow_config_flow_code","indexdef":"CREATE UNIQUE INDEX uk_sys_workflow_config_flow_code ON public.sys_workflow_config USING btree (flow_code, del_flag)"},{"tablename":"sys_workflow_config_snapshot","indexname":"idx_sys_workflow_snapshot_config","indexdef":"CREATE INDEX idx_sys_workflow_snapshot_config ON public.sys_workflow_config_snapshot USING btree (config_id, snapshot_id)"},{"tablename":"sys_workflow_config_snapshot","indexname":"idx_sys_workflow_snapshot_flow","indexdef":"CREATE INDEX idx_sys_workflow_snapshot_flow ON public.sys_workflow_config_snapshot USING btree (flow_code, version)"},{"tablename":"sys_workflow_config_snapshot","indexname":"idx_sys_workflow_snapshot_form","indexdef":"CREATE INDEX idx_sys_workflow_snapshot_form ON public.sys_workflow_config_snapshot USING btree (form_type, snapshot_id, del_flag)"},{"tablename":"sys_workflow_config_snapshot","indexname":"sys_workflow_config_snapshot_pkey","indexdef":"CREATE UNIQUE INDEX sys_workflow_config_snapshot_pkey ON public.sys_workflow_config_snapshot USING btree (snapshot_id)"},{"tablename":"sys_workflow_instance","indexname":"idx_sys_workflow_instance_assignee","indexdef":"CREATE INDEX idx_sys_workflow_instance_assignee ON public.sys_workflow_instance USING btree (current_assignee, instance_status)"},{"tablename":"sys_workflow_instance","indexname":"idx_sys_workflow_instance_flow","indexdef":"CREATE INDEX idx_sys_workflow_instance_flow ON public.sys_workflow_instance USING btree (flow_code, version)"},{"tablename":"sys_workflow_instance","indexname":"sys_workflow_instance_pkey","indexdef":"CREATE UNIQUE INDEX sys_workflow_instance_pkey ON public.sys_workflow_instance USING btree (instance_id)"},{"tablename":"sys_workflow_instance","indexname":"uk_sys_workflow_instance_business","indexdef":"CREATE UNIQUE INDEX uk_sys_workflow_instance_business ON public.sys_workflow_instance USING btree (form_key, business_id, del_flag)"},{"tablename":"sys_workflow_log","indexname":"idx_workflow_log_business","indexdef":"CREATE INDEX idx_workflow_log_business ON public.sys_workflow_log USING btree (form_key, business_id, operate_time)"},{"tablename":"sys_workflow_log","indexname":"idx_workflow_log_business_no","indexdef":"CREATE INDEX idx_workflow_log_business_no ON public.sys_workflow_log USING btree (business_no, operate_time)"},{"tablename":"sys_workflow_log","indexname":"idx_workflow_log_flow","indexdef":"CREATE INDEX idx_workflow_log_flow ON public.sys_workflow_log USING btree (flow_code, operate_time)"},{"tablename":"sys_workflow_log","indexname":"idx_workflow_log_instance","indexdef":"CREATE INDEX idx_workflow_log_instance ON public.sys_workflow_log USING btree (instance_id, operate_time, log_id)"},{"tablename":"sys_workflow_log","indexname":"idx_workflow_log_operator","indexdef":"CREATE INDEX idx_workflow_log_operator ON public.sys_workflow_log USING btree (operator_user_id, operate_time)"},{"tablename":"sys_workflow_log","indexname":"sys_workflow_log_pkey","indexdef":"CREATE UNIQUE INDEX sys_workflow_log_pkey ON public.sys_workflow_log USING btree (log_id)"},{"tablename":"sys_workflow_message","indexname":"idx_wf_message_business_time","indexdef":"CREATE INDEX idx_wf_message_business_time ON public.sys_workflow_message USING btree (form_key, business_id, create_time)"},{"tablename":"sys_workflow_message","indexname":"idx_wf_message_instance_time","indexdef":"CREATE INDEX idx_wf_message_instance_time ON public.sys_workflow_message USING btree (instance_id, create_time, message_id)"},{"tablename":"sys_workflow_message","indexname":"idx_wf_message_root_time","indexdef":"CREATE INDEX idx_wf_message_root_time ON public.sys_workflow_message USING btree (root_message_id, create_time, message_id)"},{"tablename":"sys_workflow_message","indexname":"idx_wf_message_sender_time","indexdef":"CREATE INDEX idx_wf_message_sender_time ON public.sys_workflow_message USING btree (sender_user_id, create_time)"},{"tablename":"sys_workflow_message","indexname":"sys_workflow_message_pkey","indexdef":"CREATE UNIQUE INDEX sys_workflow_message_pkey ON public.sys_workflow_message USING btree (message_id)"},{"tablename":"sys_workflow_message_recipient","indexname":"idx_wf_message_recipient_handle","indexdef":"CREATE INDEX idx_wf_message_recipient_handle ON public.sys_workflow_message_recipient USING btree (recipient_user_id, handle_status, notify_time DESC, recipient_id DESC) WHERE ((del_flag)::text = '0'::text)"},{"tablename":"sys_workflow_message_recipient","indexname":"idx_wf_message_recipient_instance","indexdef":"CREATE INDEX idx_wf_message_recipient_instance ON public.sys_workflow_message_recipient USING btree (instance_id, recipient_user_id, notify_time)"},{"tablename":"sys_workflow_message_recipient","indexname":"idx_wf_message_recipient_notify","indexdef":"CREATE INDEX idx_wf_message_recipient_notify ON public.sys_workflow_message_recipient USING btree (notify_time, recipient_id)"},{"tablename":"sys_workflow_message_recipient","indexname":"idx_wf_message_recipient_unread","indexdef":"CREATE INDEX idx_wf_message_recipient_unread ON public.sys_workflow_message_recipient USING btree (recipient_user_id, read_status, notify_time)"},{"tablename":"sys_workflow_message_recipient","indexname":"idx_wf_message_recipient_user_time","indexdef":"CREATE INDEX idx_wf_message_recipient_user_time ON public.sys_workflow_message_recipient USING btree (recipient_user_id, del_flag, notify_time, recipient_id)"},{"tablename":"sys_workflow_message_recipient","indexname":"sys_workflow_message_recipient_pkey","indexdef":"CREATE UNIQUE INDEX sys_workflow_message_recipient_pkey ON public.sys_workflow_message_recipient USING btree (recipient_id)"},{"tablename":"sys_workflow_message_recipient","indexname":"uk_wf_message_recipient_user","indexdef":"CREATE UNIQUE INDEX uk_wf_message_recipient_user ON public.sys_workflow_message_recipient USING btree (message_id, recipient_user_id)"},{"tablename":"sys_workflow_task","indexname":"idx_sys_workflow_task_assignee","indexdef":"CREATE INDEX idx_sys_workflow_task_assignee ON public.sys_workflow_task USING btree (assignee_user_id, task_status, instance_id)"},{"tablename":"sys_workflow_task","indexname":"idx_sys_workflow_task_instance","indexdef":"CREATE INDEX idx_sys_workflow_task_instance ON public.sys_workflow_task USING btree (instance_id, node_round, task_id)"},{"tablename":"sys_workflow_task","indexname":"idx_workflow_task_mail_scan","indexdef":"CREATE INDEX idx_workflow_task_mail_scan ON public.sys_workflow_task USING btree (notify_status, task_status, del_flag, notify_time, task_id)"},{"tablename":"sys_workflow_task","indexname":"idx_workflow_task_notice","indexdef":"CREATE INDEX idx_workflow_task_notice ON public.sys_workflow_task USING btree (assignee_user_id, task_status, read_status, notify_time)"},{"tablename":"sys_workflow_task","indexname":"idx_workflow_task_notify_due","indexdef":"CREATE INDEX idx_workflow_task_notify_due ON public.sys_workflow_task USING btree (notify_status, task_status, notify_time, task_id)"},{"tablename":"sys_workflow_task","indexname":"idx_workflow_task_refresh_due","indexdef":"CREATE INDEX idx_workflow_task_refresh_due ON public.sys_workflow_task USING btree (notify_status, task_status, record_type, del_flag, due_time, task_id)"},{"tablename":"sys_workflow_task","indexname":"idx_workflow_task_refresh_due_soon","indexdef":"CREATE INDEX idx_workflow_task_refresh_due_soon ON public.sys_workflow_task USING btree (notify_status, task_status, record_type, del_flag, due_soon_time, due_time, task_id)"},{"tablename":"sys_workflow_task","indexname":"idx_workflow_task_summary_due","indexdef":"CREATE INDEX idx_workflow_task_summary_due ON public.sys_workflow_task USING btree (assignee_user_id, record_type, del_flag, task_status, due_time)"},{"tablename":"sys_workflow_task","indexname":"idx_workflow_task_summary_form_done","indexdef":"CREATE INDEX idx_workflow_task_summary_form_done ON public.sys_workflow_task USING btree (assignee_user_id, record_type, del_flag, task_status, form_key, operate_time)"},{"tablename":"sys_workflow_task","indexname":"idx_workflow_task_summary_form_notify","indexdef":"CREATE INDEX idx_workflow_task_summary_form_notify ON public.sys_workflow_task USING btree (assignee_user_id, record_type, del_flag, task_status, form_key, notify_time)"},{"tablename":"sys_workflow_task","indexname":"idx_workflow_task_user_deadline","indexdef":"CREATE INDEX idx_workflow_task_user_deadline ON public.sys_workflow_task USING btree (assignee_user_id, record_type, del_flag, task_status, notify_status, deadline_remind_stage, due_soon_time, due_time, task_id)"},{"tablename":"sys_workflow_task","indexname":"idx_workflow_task_user_done","indexdef":"CREATE INDEX idx_workflow_task_user_done ON public.sys_workflow_task USING btree (assignee_user_id, record_type, del_flag, task_status, operate_time, task_id)"},{"tablename":"sys_workflow_task","indexname":"idx_workflow_task_user_instance","indexdef":"CREATE INDEX idx_workflow_task_user_instance ON public.sys_workflow_task USING btree (assignee_user_id, del_flag, record_type, instance_id, node_round, task_status)"},{"tablename":"sys_workflow_task","indexname":"idx_workflow_task_user_notice","indexdef":"CREATE INDEX idx_workflow_task_user_notice ON public.sys_workflow_task USING btree (assignee_user_id, record_type, del_flag, task_status, notify_time, task_id)"},{"tablename":"sys_workflow_task","indexname":"sys_workflow_task_pkey","indexdef":"CREATE UNIQUE INDEX sys_workflow_task_pkey ON public.sys_workflow_task USING btree (task_id)"},{"tablename":"sys_workflow_task","indexname":"uk_sys_workflow_task_user","indexdef":"CREATE UNIQUE INDEX uk_sys_workflow_task_user ON public.sys_workflow_task USING btree (instance_id, node_round, record_type, assignee_user_id, notice_kind)"}],"seed_counts":{"sf_dict_type":14,"sf_dict_data":766,"sf_dict_ref":31,"sys_workflow_config":7},"rca":[{"menu_id":156,"menu_type":"C","perms":"planManagement:rca:list","component":"planManagement/rca/index","menu_name":"意见整改单"},{"menu_id":257,"menu_type":"F","perms":"planManagement:rca:query","component":"","menu_name":"意见整改单查询"},{"menu_id":258,"menu_type":"F","perms":"planManagement:rca:add","component":"","menu_name":"意见整改单新增"},{"menu_id":259,"menu_type":"F","perms":"planManagement:rca:edit","component":"","menu_name":"意见整改单修改"},{"menu_id":260,"menu_type":"F","perms":"planManagement:rca:remove","component":"","menu_name":"意见整改单删除"},{"menu_id":261,"menu_type":"F","perms":"planManagement:rca:import","component":"","menu_name":"意见整改单导入"},{"menu_id":262,"menu_type":"F","perms":"planManagement:rca:export","component":"","menu_name":"意见整改单导出"},{"menu_id":263,"menu_type":"F","perms":"planManagement:rca:copy","component":"","menu_name":"意见整改单复制"}],"seed_sha256":"784d71b39f471b105a499e3a35f310f32ef3fc4430cfd4c08da8e4ac814d7ef8","ddl_sha256":"84adce91df176c9a75a62242575cacd7493e189e71a36789653c5107b6ca7513"}$reset_manifest$::jsonb);

-- 前置边界：仅对既有兼容安装执行；不伪造迁移标记、不自动创建系统表或全局依赖。
DO $guard$
DECLARE m jsonb; r record; key text; existing oid; source jsonb; actual jsonb;
BEGIN
    IF current_database() <> 'sfjzcms' THEN
        RAISE EXCEPTION '目标库必须是显式连接的 sfjzcms，当前：%', current_database();
    END IF;
    IF current_setting('server_version_num')::integer < 180000 OR current_setting('server_encoding') <> 'UTF8' THEN
        RAISE EXCEPTION '需要 PostgreSQL 18+ / UTF8';
    END IF;
    IF current_user <> session_user OR NOT (SELECT rolsuper FROM pg_roles WHERE rolname=current_user) THEN
        RAISE EXCEPTION '请使用管理员超级用户直接连接，以完整恢复表/序列所有者和授权';
    END IF;
    IF NOT pg_try_advisory_xact_lock(20261106, 450035) THEN
        RAISE EXCEPTION '另一个业务重置正在执行';
    END IF;
    SELECT document INTO m FROM reset_manifest;
    IF NOT EXISTS (SELECT 1 FROM sfjz_migration.state WHERE id=1 AND schema_version=1
                   AND source_database='sfjzcms_dev' AND data_verified) THEN
        RAISE EXCEPTION '既有 PostgreSQL 安装的迁移校验标记不完整';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname='sfjzcms_app') THEN
        RAISE EXCEPTION '缺少既有应用角色 sfjzcms_app，不自动创建或修改角色';
    END IF;
    FOR key IN SELECT jsonb_array_elements_text(m->'protected') LOOP
        IF to_regclass(format('public.%I',key)) IS NULL THEN
            RAISE EXCEPTION '缺少受保护系统表 %，请先完成对应系统升级',key;
        END IF;
    END LOOP;
    FOR r IN SELECT c.oid,c.relname,c.relkind,c.relispartition FROM pg_class c
             WHERE c.relnamespace='public'::regnamespace AND c.relkind IN ('r','p','f') ORDER BY c.relname LOOP
        IF NOT (m->'reset' ? r.relname OR m->'protected' ? r.relname) THEN
            RAISE EXCEPTION '发现未识别表 public.%；更新清单后再执行',r.relname;
        END IF;
        IF r.relkind<>'r' OR r.relispartition THEN
            RAISE EXCEPTION '不支持分区/外部表 %，需单独评审',r.relname;
        END IF;
        EXECUTE format('LOCK TABLE public.%I IN ACCESS EXCLUSIVE MODE',r.relname);
    END LOOP;
    -- 迁移标记也锁定并纳入提交前一致性校验。
    LOCK TABLE sfjz_migration.state IN ACCESS EXCLUSIVE MODE;
    FOR source IN SELECT * FROM jsonb_array_elements(m->'functions') LOOP
        existing := to_regprocedure(source->>'signature');
        IF existing IS NULL OR md5(pg_get_functiondef(existing)) <> source->>'digest' THEN
            RAISE EXCEPTION '共享函数不兼容：%；脚本不会覆盖共享函数',source->>'signature';
        END IF;
    END LOOP;
    FOR source IN SELECT * FROM jsonb_array_elements(m->'collations') LOOP
        SELECT jsonb_build_object('collname',collname,'collprovider',collprovider::text,
            'collisdeterministic',collisdeterministic,'colllocale',colllocale,
            'collcollate',collcollate,'collctype',collctype) INTO actual
        FROM pg_collation WHERE collnamespace='public'::regnamespace AND collname=source->>'collname';
        IF actual IS DISTINCT FROM source THEN RAISE EXCEPTION '排序规则不兼容：%',source->>'collname'; END IF;
    END LOOP;
    IF EXISTS (SELECT 1 FROM pg_inherits i JOIN pg_class c ON c.oid=i.inhrelid
               JOIN pg_class p ON p.oid=i.inhparent
               WHERE (c.relnamespace='public'::regnamespace AND m->'reset' ? c.relname)
                  OR (p.relnamespace='public'::regnamespace AND m->'reset' ? p.relname)) THEN
        RAISE EXCEPTION '重建表存在继承关系，需要单独评审';
    END IF;
    -- 外部外键、视图及显式依赖表类型的函数不能随业务表一起删除。
    FOR r IN SELECT DISTINCT pg_describe_object(d.classid,d.objid,d.objsubid) AS dependent
        FROM pg_depend d JOIN pg_class c ON c.oid=d.refobjid
        WHERE d.refclassid='pg_class'::regclass AND c.relnamespace='public'::regnamespace
          AND m->'reset' ? c.relname AND d.deptype='n'
          AND (d.classid IN ('pg_rewrite'::regclass,'pg_proc'::regclass)
            OR (d.classid='pg_constraint'::regclass AND EXISTS
                (SELECT 1 FROM pg_constraint k JOIN pg_class own ON own.oid=k.conrelid
                 WHERE k.oid=d.objid AND NOT (own.relnamespace='public'::regnamespace AND m->'reset' ? own.relname))))
    LOOP RAISE EXCEPTION '发现保护范围外依赖：%',r.dependent; END LOOP;
END
$guard$;

-- 按稳定业务标识映射菜单，绝不假定来源库与线上 menu_id 一致。
CREATE TEMP TABLE reset_menu_map(source_id bigint PRIMARY KEY,target_id bigint NOT NULL) ON COMMIT DROP;
CREATE TEMP TABLE reset_rca_menu(menu_id bigint PRIMARY KEY,new_name text NOT NULL) ON COMMIT DROP;
DO $menus$
DECLARE m jsonb; source jsonb; candidates bigint[]; source_id bigint;
BEGIN
    SELECT document INTO m FROM reset_manifest;
    FOR source IN SELECT * FROM jsonb_array_elements((m->'menus') || (m->'rca')) LOOP
        source_id := (source->>'menu_id')::bigint;
        IF nullif(source->>'perms','') IS NULL AND nullif(source->>'component','') IS NULL THEN
            RAISE EXCEPTION '来源菜单缺少稳定标识：%',source_id;
        END IF;
        SELECT array_agg(menu_id ORDER BY menu_id) INTO candidates FROM public.sys_menu
        WHERE del_flag='0' AND menu_type=source->>'menu_type'
          AND (nullif(source->>'perms','') IS NULL OR perms=source->>'perms')
          AND (nullif(source->>'component','') IS NULL OR component=source->>'component');
        IF coalesce(cardinality(candidates),0)<>1 THEN
            RAISE EXCEPTION '菜单匹配缺失或不唯一：来源 ID %，perms=%，component=%',source_id,source->>'perms',source->>'component';
        END IF;
        INSERT INTO reset_menu_map VALUES(source_id,candidates[1]) ON CONFLICT ON CONSTRAINT reset_menu_map_pkey DO NOTHING;
    END LOOP;
    INSERT INTO reset_rca_menu SELECT map.target_id,r->>'menu_name'
    FROM jsonb_array_elements(m->'rca') r JOIN reset_menu_map map ON map.source_id=(r->>'menu_id')::bigint;
END
$menus$;

-- 一致性摘要覆盖结构、索引、触发器、注释、授权和数据；RCA 只豁免目标行的 menu_name。
CREATE FUNCTION pg_temp.reset_table_state(target oid, normalize_rca boolean DEFAULT false)
RETURNS jsonb LANGUAGE plpgsql AS $fn$
DECLARE state jsonb; data_digest text; expression text;
BEGIN
    expression := CASE WHEN normalize_rca
        THEN 'CASE WHEN t.menu_id IN (SELECT menu_id FROM pg_temp.reset_rca_menu) THEN to_jsonb(t)-''menu_name'' ELSE to_jsonb(t) END'
        ELSE 'to_jsonb(t)' END;
    EXECUTE format('SELECT md5(count(*)::text || '':'' || coalesce(string_agg(digest,'''' ORDER BY digest COLLATE "C"),''''))
                    FROM (SELECT md5((%s)::text) AS digest FROM %s t) h',expression,target::regclass) INTO data_digest;
    SELECT jsonb_build_object(
        'owner',c.relowner,'acl',c.relacl,'options',c.reloptions,'rls',c.relrowsecurity,
        'force_rls',c.relforcerowsecurity,'replica',c.relreplident,'persistence',c.relpersistence,
        'comment',obj_description(c.oid,'pg_class'),'rows',data_digest,
        'columns',(SELECT jsonb_agg(jsonb_build_array(a.attname,format_type(a.atttypid,a.atttypmod),
             a.attnotnull,a.attidentity,a.attgenerated,a.attcollation,a.attacl,a.attstorage,a.attcompression,
             pg_get_expr(d.adbin,d.adrelid),col_description(c.oid,a.attnum)) ORDER BY a.attnum)
             FROM pg_attribute a LEFT JOIN pg_attrdef d ON d.adrelid=a.attrelid AND d.adnum=a.attnum
             WHERE a.attrelid=c.oid AND a.attnum>0 AND NOT a.attisdropped),
        'constraints',(SELECT jsonb_agg(jsonb_build_array(conname,pg_get_constraintdef(oid)) ORDER BY conname COLLATE "C")
             FROM pg_constraint WHERE conrelid=c.oid),
        'indexes',(SELECT jsonb_agg(pg_get_indexdef(indexrelid) ORDER BY indexrelid::regclass::text COLLATE "C")
             FROM pg_index WHERE indrelid=c.oid),
        'triggers',(SELECT jsonb_agg(jsonb_build_array(tgname,tgenabled,pg_get_triggerdef(oid)) ORDER BY tgname COLLATE "C")
             FROM pg_trigger WHERE tgrelid=c.oid AND NOT tgisinternal),
        'policies',(SELECT jsonb_agg(to_jsonb(p) ORDER BY polname COLLATE "C") FROM pg_policy p WHERE polrelid=c.oid),
        'rules',(SELECT jsonb_agg(pg_get_ruledef(oid) ORDER BY rulename COLLATE "C") FROM pg_rewrite WHERE ev_class=c.oid)
    ) INTO state FROM pg_class c WHERE c.oid=target;
    RETURN state;
END
$fn$;

CREATE TEMP TABLE reset_protected_before(table_name text PRIMARY KEY,state jsonb NOT NULL) ON COMMIT DROP;
INSERT INTO reset_protected_before
SELECT t,pg_temp.reset_table_state(format('public.%I',t)::regclass,t='sys_menu')
FROM reset_manifest CROSS JOIN LATERAL jsonb_array_elements_text(document->'protected') t;
INSERT INTO reset_protected_before VALUES('sfjz_migration.state',pg_temp.reset_table_state('sfjz_migration.state'::regclass));

CREATE FUNCTION pg_temp.reset_sequence_state(target oid) RETURNS jsonb LANGUAGE plpgsql AS $fn$
DECLARE value jsonb; definition jsonb;
BEGIN
    EXECUTE format('SELECT jsonb_build_object(''last_value'',last_value,''is_called'',is_called) FROM %s',target::regclass) INTO value;
    SELECT to_jsonb(s)-'seqrelid' || jsonb_build_object('owner',c.relowner,'acl',c.relacl)
    INTO definition FROM pg_sequence s JOIN pg_class c ON c.oid=s.seqrelid WHERE s.seqrelid=target;
    RETURN definition || value;
END
$fn$;
CREATE TEMP TABLE reset_protected_sequences(sequence_oid oid PRIMARY KEY,state jsonb) ON COMMIT DROP;
INSERT INTO reset_protected_sequences
SELECT DISTINCT s.oid,pg_temp.reset_sequence_state(s.oid)
FROM reset_protected_before p JOIN pg_namespace n ON n.nspname='public'
JOIN pg_class c ON c.relnamespace=n.oid AND c.relname=p.table_name
JOIN pg_attribute a ON a.attrelid=c.oid AND a.attnum>0 AND NOT a.attisdropped
JOIN pg_class s ON s.oid=pg_get_serial_sequence(format('public.%I',c.relname),a.attname)::regclass;

-- 重建前保存线上所有者、授权及序列预留高水位，避免旧通知/邮件指向新单据。
CREATE FUNCTION pg_temp.reset_acl(target oid,kind "char") RETURNS jsonb LANGUAGE sql AS $fn$
    SELECT coalesce(jsonb_agg(jsonb_build_object('grantor',pg_get_userbyid(x.grantor),
        'grantee',CASE WHEN x.grantee=0 THEN 'PUBLIC' ELSE pg_get_userbyid(x.grantee) END,
        'privilege',x.privilege_type,'grantable',x.is_grantable)
        ORDER BY x.grantor,x.grantee,x.privilege_type), '[]'::jsonb)
    FROM pg_class c CROSS JOIN LATERAL aclexplode(coalesce(c.relacl,acldefault(kind,c.relowner))) x WHERE c.oid=target;
$fn$;
CREATE TEMP TABLE reset_object_acl(kind text,object_name text,owner_name name,acl jsonb,
    PRIMARY KEY(kind,object_name)) ON COMMIT DROP;
CREATE TEMP TABLE reset_highwater(sequence_name text PRIMARY KEY,next_id numeric NOT NULL) ON COMMIT DROP;
DO $capture$
DECLARE m jsonb; t text; r jsonb; existing oid; old_seq oid; owner_name name; next_id numeric; seq_state jsonb;
BEGIN
    SELECT document INTO m FROM reset_manifest;
    FOR t IN SELECT jsonb_array_elements_text(m->'reset') LOOP
        existing := to_regclass(format('public.%I',t));
        IF existing IS NOT NULL THEN
            IF EXISTS (SELECT 1 FROM pg_attribute WHERE attrelid=existing AND attnum>0 AND attacl IS NOT NULL) THEN
                RAISE EXCEPTION '业务表 % 存在列级授权，需要单独迁移',t;
            END IF;
            IF EXISTS (SELECT 1 FROM pg_class WHERE oid=existing AND (relrowsecurity OR relforcerowsecurity)) THEN
                RAISE EXCEPTION '业务表 % 存在行级安全策略，需要单独迁移',t;
            END IF;
            SELECT pg_get_userbyid(relowner) INTO owner_name FROM pg_class WHERE oid=existing;
            INSERT INTO reset_object_acl VALUES('TABLE',t,owner_name,pg_temp.reset_acl(existing,'r'));
        END IF;
    END LOOP;
    FOR r IN SELECT * FROM jsonb_array_elements(m->'sequences') LOOP
        next_id := (r->>'seqstart')::numeric;
        existing := to_regclass(format('public.%I',r->>'table_name'));
        IF existing IS NOT NULL THEN
            EXECUTE format('SELECT greatest(%s,coalesce(max(%I),0)+1) FROM %s',next_id,r->>'column_name',existing::regclass) INTO next_id;
            old_seq := pg_get_serial_sequence(format('public.%I',r->>'table_name'),r->>'column_name')::regclass;
            IF old_seq IS NOT NULL THEN
                seq_state := pg_temp.reset_sequence_state(old_seq);
                next_id := greatest(next_id,(seq_state->>'last_value')::numeric + CASE WHEN (seq_state->>'is_called')::boolean THEN 1 ELSE 0 END);
                SELECT pg_get_userbyid(relowner) INTO owner_name FROM pg_class WHERE oid=old_seq;
                INSERT INTO reset_object_acl VALUES('SEQUENCE',r->>'sequence_name',owner_name,pg_temp.reset_acl(old_seq,'S'));
            END IF;
        END IF;
        IF next_id>(r->>'seqmax')::numeric THEN RAISE EXCEPTION '序列 % 已超出可用范围',r->>'sequence_name'; END IF;
        INSERT INTO reset_highwater VALUES(r->>'sequence_name',next_id);
    END LOOP;
END
$capture$;

-- 仅删除冻结清单内表；原表不存在时也可补建。禁止 CASCADE，额外依赖将使整个事务回滚。
DO $drop_business$
DECLARE names text;
BEGIN
    SELECT string_agg(format('public.%I',t),',' ORDER BY t COLLATE "C") INTO names
    FROM reset_manifest CROSS JOIN LATERAL jsonb_array_elements_text(document->'reset') t;
    EXECUTE 'DROP TABLE IF EXISTS ' || names;
END
$drop_business$;

-- 原生 pg_dump pre-data：只包含上述业务表及其自有序列，绝无系统表/共享函数定义。
--
-- PostgreSQL database dump
--


-- Dumped from database version 18.6
-- Dumped by pg_dump version 18.6



--
-- Name: sf_cnnc_quality_plan_change; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sf_cnnc_quality_plan_change (
    change_id bigint NOT NULL,
    source_plan_id bigint,
    change_no character varying(100) NOT NULL COLLATE public.sfjz_ai_ci,
    quality_plan_name character varying(255) NOT NULL COLLATE public.sfjz_ai_ci,
    quality_plan_no character varying(100) NOT NULL COLLATE public.sfjz_ai_ci,
    version character varying(50) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    supplier_name character varying(255) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    qa_grade character varying(50) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    spec_grade character varying(50) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    contract_no character varying(100) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    equipment_name character varying(255) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    part_name character varying(255) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    reason_desc text COLLATE public.sfjz_ai_ci,
    category_process text COLLATE public.sfjz_ai_ci,
    category_standard text COLLATE public.sfjz_ai_ci,
    category_control_point text COLLATE public.sfjz_ai_ci,
    sign_json text COLLATE public.sfjz_ai_ci,
    status smallint DEFAULT '0'::smallint NOT NULL,
    stage smallint DEFAULT '1'::smallint NOT NULL,
    workflow_instance_id bigint,
    form_json text COLLATE public.sfjz_ai_ci,
    attachment_json text COLLATE public.sfjz_ai_ci,
    del_flag character varying(20) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    create_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    create_user_id bigint,
    create_time timestamp(0) without time zone,
    update_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    update_user_id bigint,
    update_time timestamp(0) without time zone,
    remark character varying(500) COLLATE public.sfjz_ai_ci,
    CONSTRAINT sf_cnnc_quality_plan_change_stage_check CHECK (((stage >= 0) AND (stage <= 255))),
    CONSTRAINT sf_cnnc_quality_plan_change_status_check CHECK (((status >= 0) AND (status <= 255)))
);


--
-- Name: TABLE sf_cnnc_quality_plan_change; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sf_cnnc_quality_plan_change IS '中核质量计划变更单表';


--
-- Name: COLUMN sf_cnnc_quality_plan_change.change_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_cnnc_quality_plan_change.change_id IS '中核质量计划变更单ID';


--
-- Name: COLUMN sf_cnnc_quality_plan_change.source_plan_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_cnnc_quality_plan_change.source_plan_id IS '关联的中核质量计划ID';


--
-- Name: COLUMN sf_cnnc_quality_plan_change.change_no; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_cnnc_quality_plan_change.change_no IS '变更单编号';


--
-- Name: COLUMN sf_cnnc_quality_plan_change.quality_plan_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_cnnc_quality_plan_change.quality_plan_name IS '继承的质量计划名称快照';


--
-- Name: COLUMN sf_cnnc_quality_plan_change.quality_plan_no; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_cnnc_quality_plan_change.quality_plan_no IS '继承的质量计划编号快照';


--
-- Name: COLUMN sf_cnnc_quality_plan_change.version; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_cnnc_quality_plan_change.version IS '版本';


--
-- Name: COLUMN sf_cnnc_quality_plan_change.supplier_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_cnnc_quality_plan_change.supplier_name IS '供应商名称';


--
-- Name: COLUMN sf_cnnc_quality_plan_change.qa_grade; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_cnnc_quality_plan_change.qa_grade IS '质保等级';


--
-- Name: COLUMN sf_cnnc_quality_plan_change.spec_grade; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_cnnc_quality_plan_change.spec_grade IS '规范等级';


--
-- Name: COLUMN sf_cnnc_quality_plan_change.contract_no; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_cnnc_quality_plan_change.contract_no IS '合同包号';


--
-- Name: COLUMN sf_cnnc_quality_plan_change.equipment_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_cnnc_quality_plan_change.equipment_name IS '设备名称';


--
-- Name: COLUMN sf_cnnc_quality_plan_change.part_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_cnnc_quality_plan_change.part_name IS '零部件名称';


--
-- Name: COLUMN sf_cnnc_quality_plan_change.reason_desc; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_cnnc_quality_plan_change.reason_desc IS '质量计划变更原因描述';


--
-- Name: COLUMN sf_cnnc_quality_plan_change.category_process; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_cnnc_quality_plan_change.category_process IS '工序序号和内容的变更说明';


--
-- Name: COLUMN sf_cnnc_quality_plan_change.category_standard; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_cnnc_quality_plan_change.category_standard IS '适用标准/文件名称或编号的变更说明';


--
-- Name: COLUMN sf_cnnc_quality_plan_change.category_control_point; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_cnnc_quality_plan_change.category_control_point IS '质量控制点类型的变更说明';


--
-- Name: COLUMN sf_cnnc_quality_plan_change.sign_json; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_cnnc_quality_plan_change.sign_json IS '编制/审核/批准/监造签字JSON';


--
-- Name: COLUMN sf_cnnc_quality_plan_change.status; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_cnnc_quality_plan_change.status IS '状态（0草稿 1待编审签 2待监造确认 3已批准 4已关闭 5异常终止）';


--
-- Name: COLUMN sf_cnnc_quality_plan_change.stage; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_cnnc_quality_plan_change.stage IS '阶段（1变更申请编制 2编审签确认 3监造确认 4完成）';


--
-- Name: COLUMN sf_cnnc_quality_plan_change.workflow_instance_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_cnnc_quality_plan_change.workflow_instance_id IS '通用流程实例ID';


--
-- Name: COLUMN sf_cnnc_quality_plan_change.form_json; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_cnnc_quality_plan_change.form_json IS '表单内容JSON';


--
-- Name: COLUMN sf_cnnc_quality_plan_change.attachment_json; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_cnnc_quality_plan_change.attachment_json IS '附件JSON';


--
-- Name: COLUMN sf_cnnc_quality_plan_change.del_flag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_cnnc_quality_plan_change.del_flag IS '删除标记：0未删除，删除后写入本行自增主键值';


--
-- Name: COLUMN sf_cnnc_quality_plan_change.create_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_cnnc_quality_plan_change.create_by IS '创建者';


--
-- Name: COLUMN sf_cnnc_quality_plan_change.create_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_cnnc_quality_plan_change.create_user_id IS '创建人用户ID';


--
-- Name: COLUMN sf_cnnc_quality_plan_change.create_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_cnnc_quality_plan_change.create_time IS '创建时间';


--
-- Name: COLUMN sf_cnnc_quality_plan_change.update_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_cnnc_quality_plan_change.update_by IS '更新者';


--
-- Name: COLUMN sf_cnnc_quality_plan_change.update_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_cnnc_quality_plan_change.update_user_id IS '更新人用户ID';


--
-- Name: COLUMN sf_cnnc_quality_plan_change.update_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_cnnc_quality_plan_change.update_time IS '更新时间';


--
-- Name: COLUMN sf_cnnc_quality_plan_change.remark; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_cnnc_quality_plan_change.remark IS '备注';


--
-- Name: sf_cnnc_quality_plan_change_change_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.sf_cnnc_quality_plan_change ALTER COLUMN change_id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.sf_cnnc_quality_plan_change_change_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: sf_component_plan; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sf_component_plan (
    plan_id bigint NOT NULL,
    plan_month character varying(7) NOT NULL COLLATE public.sfjz_ai_ci,
    source_file_name character varying(255) COLLATE public.sfjz_ai_ci,
    detail_count integer DEFAULT 0 NOT NULL,
    job_no_count integer DEFAULT 0 NOT NULL,
    del_flag character varying(20) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    create_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    create_user_id bigint,
    create_time timestamp(0) without time zone,
    update_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    update_user_id bigint,
    update_time timestamp(0) without time zone,
    remark character varying(500) COLLATE public.sfjz_ai_ci,
    imported_flag smallint DEFAULT 0 NOT NULL,
    CONSTRAINT sf_component_plan_imported_flag_check CHECK ((imported_flag = ANY (ARRAY[0, 1])))
);


--
-- Name: TABLE sf_component_plan; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sf_component_plan IS '部套件月度计划表';


--
-- Name: COLUMN sf_component_plan.plan_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_component_plan.plan_id IS '部套件计划ID';


--
-- Name: COLUMN sf_component_plan.plan_month; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_component_plan.plan_month IS '计划年月，格式yyyy-MM';


--
-- Name: COLUMN sf_component_plan.source_file_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_component_plan.source_file_name IS '来源文件名称';


--
-- Name: COLUMN sf_component_plan.detail_count; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_component_plan.detail_count IS '明细条数';


--
-- Name: COLUMN sf_component_plan.job_no_count; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_component_plan.job_no_count IS '工号数量';


--
-- Name: COLUMN sf_component_plan.del_flag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_component_plan.del_flag IS '删除标记：0未删除，删除后写入本行自增主键值';


--
-- Name: COLUMN sf_component_plan.create_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_component_plan.create_by IS '创建者';


--
-- Name: COLUMN sf_component_plan.create_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_component_plan.create_user_id IS '创建人用户ID';


--
-- Name: COLUMN sf_component_plan.create_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_component_plan.create_time IS '创建时间';


--
-- Name: COLUMN sf_component_plan.update_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_component_plan.update_by IS '更新者';


--
-- Name: COLUMN sf_component_plan.update_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_component_plan.update_user_id IS '更新人用户ID';


--
-- Name: COLUMN sf_component_plan.update_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_component_plan.update_time IS '更新时间';


--
-- Name: COLUMN sf_component_plan.remark; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_component_plan.remark IS '备注';


--
-- Name: COLUMN sf_component_plan.imported_flag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_component_plan.imported_flag IS '成功确认导入来源：0其他来源，1导入计划';


--
-- Name: sf_component_plan_detail; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sf_component_plan_detail (
    detail_id bigint NOT NULL,
    plan_id bigint NOT NULL,
    job_no character varying(100) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    product_type character varying(100) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    ref_drawing_no character varying(100) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    component_name character varying(100) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    process_name character varying(100) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    process_value character varying(100) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    start_date date NOT NULL,
    finish_date date NOT NULL,
    work_area character varying(100) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    del_flag character varying(20) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    create_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    create_user_id bigint,
    create_time timestamp(0) without time zone,
    update_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    update_user_id bigint,
    update_time timestamp(0) without time zone,
    remark character varying(500) COLLATE public.sfjz_ai_ci
);


--
-- Name: TABLE sf_component_plan_detail; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sf_component_plan_detail IS '部套件计划工序明细表';


--
-- Name: COLUMN sf_component_plan_detail.detail_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_component_plan_detail.detail_id IS '部套件计划明细ID';


--
-- Name: COLUMN sf_component_plan_detail.plan_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_component_plan_detail.plan_id IS '部套件计划ID';


--
-- Name: COLUMN sf_component_plan_detail.job_no; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_component_plan_detail.job_no IS '工号';


--
-- Name: COLUMN sf_component_plan_detail.product_type; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_component_plan_detail.product_type IS '产品类型';


--
-- Name: COLUMN sf_component_plan_detail.ref_drawing_no; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_component_plan_detail.ref_drawing_no IS '参考图号';


--
-- Name: COLUMN sf_component_plan_detail.component_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_component_plan_detail.component_name IS '名称';


--
-- Name: COLUMN sf_component_plan_detail.process_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_component_plan_detail.process_name IS '工序';


--
-- Name: COLUMN sf_component_plan_detail.process_value; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_component_plan_detail.process_value IS '工序业务字典值，匹配plan_process字典value';


--
-- Name: COLUMN sf_component_plan_detail.start_date; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_component_plan_detail.start_date IS '开工日期';


--
-- Name: COLUMN sf_component_plan_detail.finish_date; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_component_plan_detail.finish_date IS '完工日期';


--
-- Name: COLUMN sf_component_plan_detail.work_area; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_component_plan_detail.work_area IS '工区字典值（sf_dict_data.dict_value）';


--
-- Name: COLUMN sf_component_plan_detail.del_flag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_component_plan_detail.del_flag IS '删除标记：0未删除，删除后写入本行自增主键值';


--
-- Name: COLUMN sf_component_plan_detail.create_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_component_plan_detail.create_by IS '创建者';


--
-- Name: COLUMN sf_component_plan_detail.create_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_component_plan_detail.create_user_id IS '创建人用户ID';


--
-- Name: COLUMN sf_component_plan_detail.create_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_component_plan_detail.create_time IS '创建时间';


--
-- Name: COLUMN sf_component_plan_detail.update_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_component_plan_detail.update_by IS '更新者';


--
-- Name: COLUMN sf_component_plan_detail.update_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_component_plan_detail.update_user_id IS '更新人用户ID';


--
-- Name: COLUMN sf_component_plan_detail.update_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_component_plan_detail.update_time IS '更新时间';


--
-- Name: COLUMN sf_component_plan_detail.remark; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_component_plan_detail.remark IS '备注';


--
-- Name: sf_component_plan_detail_detail_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.sf_component_plan_detail ALTER COLUMN detail_id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.sf_component_plan_detail_detail_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: sf_component_plan_plan_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.sf_component_plan ALTER COLUMN plan_id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.sf_component_plan_plan_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: sf_dict_data; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sf_dict_data (
    dict_code bigint NOT NULL,
    dict_id bigint NOT NULL,
    dict_sort integer DEFAULT 0,
    dict_label character varying(100) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    dict_value character varying(100) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    css_class character varying(100) COLLATE public.sfjz_ai_ci,
    list_class character varying(100) COLLATE public.sfjz_ai_ci,
    is_default smallint DEFAULT '0'::smallint NOT NULL,
    status character varying(1) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    del_flag character varying(20) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    create_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    create_user_id bigint,
    create_time timestamp(0) without time zone,
    update_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    update_user_id bigint,
    update_time timestamp(0) without time zone,
    remark character varying(500) COLLATE public.sfjz_ai_ci,
    CONSTRAINT sf_dict_data_is_default_check CHECK (((is_default >= 0) AND (is_default <= 255)))
);


--
-- Name: TABLE sf_dict_data; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sf_dict_data IS '业务字典数据表';


--
-- Name: COLUMN sf_dict_data.dict_code; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dict_data.dict_code IS '字典编码';


--
-- Name: COLUMN sf_dict_data.dict_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dict_data.dict_id IS '字典类型ID';


--
-- Name: COLUMN sf_dict_data.dict_sort; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dict_data.dict_sort IS '字典排序';


--
-- Name: COLUMN sf_dict_data.dict_label; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dict_data.dict_label IS '字典标签';


--
-- Name: COLUMN sf_dict_data.dict_value; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dict_data.dict_value IS '字典键值';


--
-- Name: COLUMN sf_dict_data.css_class; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dict_data.css_class IS '样式属性';


--
-- Name: COLUMN sf_dict_data.list_class; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dict_data.list_class IS '表格回显样式';


--
-- Name: COLUMN sf_dict_data.is_default; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dict_data.is_default IS '是否默认（0否 1是）';


--
-- Name: COLUMN sf_dict_data.status; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dict_data.status IS '状态（0正常 1停用）';


--
-- Name: COLUMN sf_dict_data.del_flag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dict_data.del_flag IS '删除标记：0未删除，删除后写入本行自增主键值';


--
-- Name: COLUMN sf_dict_data.create_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dict_data.create_by IS '创建者';


--
-- Name: COLUMN sf_dict_data.create_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dict_data.create_user_id IS '创建人用户ID';


--
-- Name: COLUMN sf_dict_data.create_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dict_data.create_time IS '创建时间';


--
-- Name: COLUMN sf_dict_data.update_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dict_data.update_by IS '更新者';


--
-- Name: COLUMN sf_dict_data.update_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dict_data.update_user_id IS '更新人用户ID';


--
-- Name: COLUMN sf_dict_data.update_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dict_data.update_time IS '更新时间';


--
-- Name: COLUMN sf_dict_data.remark; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dict_data.remark IS '备注';


--
-- Name: sf_dict_data_dict_code_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.sf_dict_data ALTER COLUMN dict_code ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.sf_dict_data_dict_code_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: sf_dict_ref; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sf_dict_ref (
    ref_id bigint NOT NULL,
    dict_id bigint NOT NULL,
    menu_id bigint NOT NULL,
    create_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    create_user_id bigint,
    create_time timestamp(0) without time zone
);


--
-- Name: TABLE sf_dict_ref; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sf_dict_ref IS '业务字典引用页面字段表';


--
-- Name: COLUMN sf_dict_ref.ref_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dict_ref.ref_id IS '引用主键';


--
-- Name: COLUMN sf_dict_ref.dict_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dict_ref.dict_id IS '字典类型ID';


--
-- Name: COLUMN sf_dict_ref.menu_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dict_ref.menu_id IS '引用页面菜单ID';


--
-- Name: COLUMN sf_dict_ref.create_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dict_ref.create_by IS '创建者';


--
-- Name: COLUMN sf_dict_ref.create_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dict_ref.create_user_id IS '创建人用户ID';


--
-- Name: COLUMN sf_dict_ref.create_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dict_ref.create_time IS '创建时间';


--
-- Name: sf_dict_ref_ref_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.sf_dict_ref ALTER COLUMN ref_id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.sf_dict_ref_ref_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: sf_dict_type; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sf_dict_type (
    dict_id bigint NOT NULL,
    menu_id bigint NOT NULL,
    dict_name character varying(100) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    dict_type character varying(100) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    status character varying(1) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    del_flag character varying(20) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    create_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    create_user_id bigint,
    create_time timestamp(0) without time zone,
    update_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    update_user_id bigint,
    update_time timestamp(0) without time zone,
    remark character varying(500) COLLATE public.sfjz_ai_ci
);


--
-- Name: TABLE sf_dict_type; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sf_dict_type IS '业务字典类型表';


--
-- Name: COLUMN sf_dict_type.dict_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dict_type.dict_id IS '字典主键';


--
-- Name: COLUMN sf_dict_type.menu_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dict_type.menu_id IS '引用页面菜单ID';


--
-- Name: COLUMN sf_dict_type.dict_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dict_type.dict_name IS '字典名称';


--
-- Name: COLUMN sf_dict_type.dict_type; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dict_type.dict_type IS '字典类型';


--
-- Name: COLUMN sf_dict_type.status; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dict_type.status IS '状态（0正常 1停用）';


--
-- Name: COLUMN sf_dict_type.del_flag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dict_type.del_flag IS '删除标记：0未删除，删除后写入本行自增主键值';


--
-- Name: COLUMN sf_dict_type.create_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dict_type.create_by IS '创建者';


--
-- Name: COLUMN sf_dict_type.create_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dict_type.create_user_id IS '创建人用户ID';


--
-- Name: COLUMN sf_dict_type.create_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dict_type.create_time IS '创建时间';


--
-- Name: COLUMN sf_dict_type.update_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dict_type.update_by IS '更新者';


--
-- Name: COLUMN sf_dict_type.update_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dict_type.update_user_id IS '更新人用户ID';


--
-- Name: COLUMN sf_dict_type.update_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dict_type.update_time IS '更新时间';


--
-- Name: COLUMN sf_dict_type.remark; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dict_type.remark IS '备注';


--
-- Name: sf_dict_type_dict_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.sf_dict_type ALTER COLUMN dict_id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.sf_dict_type_dict_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: sf_dispatch_import_log; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sf_dispatch_import_log (
    log_id bigint NOT NULL,
    plan_id bigint,
    plan_cycle character varying(20) COLLATE public.sfjz_ai_ci,
    meeting_title character varying(255) COLLATE public.sfjz_ai_ci,
    file_name character varying(255) NOT NULL COLLATE public.sfjz_ai_ci,
    total_rows integer DEFAULT 0 NOT NULL,
    success_rows integer DEFAULT 0 NOT NULL,
    skipped_rows integer DEFAULT 0 NOT NULL,
    error_count integer DEFAULT 0 NOT NULL,
    import_status character varying(1) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    oper_name character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    import_time timestamp(0) without time zone NOT NULL,
    del_flag character varying(20) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    remark character varying(500) COLLATE public.sfjz_ai_ci
);


--
-- Name: TABLE sf_dispatch_import_log; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sf_dispatch_import_log IS '生产调度计划导入日志表';


--
-- Name: COLUMN sf_dispatch_import_log.log_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_import_log.log_id IS '导入日志ID';


--
-- Name: COLUMN sf_dispatch_import_log.plan_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_import_log.plan_id IS '生产调度计划ID';


--
-- Name: COLUMN sf_dispatch_import_log.plan_cycle; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_import_log.plan_cycle IS '调度周期';


--
-- Name: COLUMN sf_dispatch_import_log.meeting_title; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_import_log.meeting_title IS '纪要标题';


--
-- Name: COLUMN sf_dispatch_import_log.file_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_import_log.file_name IS '导入文件名称';


--
-- Name: COLUMN sf_dispatch_import_log.total_rows; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_import_log.total_rows IS '总行数';


--
-- Name: COLUMN sf_dispatch_import_log.success_rows; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_import_log.success_rows IS '成功行数';


--
-- Name: COLUMN sf_dispatch_import_log.skipped_rows; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_import_log.skipped_rows IS '跳过行数';


--
-- Name: COLUMN sf_dispatch_import_log.error_count; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_import_log.error_count IS '错误数量';


--
-- Name: COLUMN sf_dispatch_import_log.import_status; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_import_log.import_status IS '导入状态（0成功 1部分成功 2失败）';


--
-- Name: COLUMN sf_dispatch_import_log.oper_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_import_log.oper_name IS '操作人';


--
-- Name: COLUMN sf_dispatch_import_log.import_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_import_log.import_time IS '导入时间';


--
-- Name: COLUMN sf_dispatch_import_log.del_flag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_import_log.del_flag IS '删除标记：0未删除，删除后写入本行自增主键值';


--
-- Name: COLUMN sf_dispatch_import_log.remark; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_import_log.remark IS '备注';


--
-- Name: sf_dispatch_import_log_error; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sf_dispatch_import_log_error (
    error_id bigint NOT NULL,
    log_id bigint NOT NULL,
    row_number integer NOT NULL,
    job_no character varying(100) COLLATE public.sfjz_ai_ci,
    reason character varying(500) NOT NULL COLLATE public.sfjz_ai_ci,
    create_time timestamp(0) without time zone
);


--
-- Name: TABLE sf_dispatch_import_log_error; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sf_dispatch_import_log_error IS '生产调度计划导入行级错误表';


--
-- Name: COLUMN sf_dispatch_import_log_error.error_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_import_log_error.error_id IS '导入错误ID';


--
-- Name: COLUMN sf_dispatch_import_log_error.log_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_import_log_error.log_id IS '导入日志ID';


--
-- Name: COLUMN sf_dispatch_import_log_error.row_number; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_import_log_error.row_number IS 'Excel行号';


--
-- Name: COLUMN sf_dispatch_import_log_error.job_no; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_import_log_error.job_no IS '工号';


--
-- Name: COLUMN sf_dispatch_import_log_error.reason; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_import_log_error.reason IS '错误原因';


--
-- Name: COLUMN sf_dispatch_import_log_error.create_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_import_log_error.create_time IS '创建时间';


--
-- Name: sf_dispatch_import_log_error_error_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.sf_dispatch_import_log_error ALTER COLUMN error_id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.sf_dispatch_import_log_error_error_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: sf_dispatch_import_log_log_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.sf_dispatch_import_log ALTER COLUMN log_id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.sf_dispatch_import_log_log_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: sf_dispatch_plan; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sf_dispatch_plan (
    plan_id bigint NOT NULL,
    plan_cycle character varying(20) NOT NULL COLLATE public.sfjz_ai_ci,
    meeting_title character varying(255) NOT NULL COLLATE public.sfjz_ai_ci,
    meeting_date date NOT NULL,
    source_file_name character varying(255) COLLATE public.sfjz_ai_ci,
    manufacturing_plan_count integer DEFAULT 0 NOT NULL,
    del_flag character varying(20) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    create_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    create_user_id bigint,
    create_time timestamp(0) without time zone,
    update_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    update_user_id bigint,
    update_time timestamp(0) without time zone,
    remark character varying(500) COLLATE public.sfjz_ai_ci,
    imported_flag smallint DEFAULT 0 NOT NULL,
    CONSTRAINT sf_dispatch_plan_imported_flag_check CHECK ((imported_flag = ANY (ARRAY[0, 1])))
);


--
-- Name: TABLE sf_dispatch_plan; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sf_dispatch_plan IS '生产调度计划台账表';


--
-- Name: COLUMN sf_dispatch_plan.plan_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_plan.plan_id IS '生产调度计划ID';


--
-- Name: COLUMN sf_dispatch_plan.plan_cycle; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_plan.plan_cycle IS '调度周期';


--
-- Name: COLUMN sf_dispatch_plan.meeting_title; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_plan.meeting_title IS '纪要标题';


--
-- Name: COLUMN sf_dispatch_plan.meeting_date; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_plan.meeting_date IS '会议日期，默认取导入日期';


--
-- Name: COLUMN sf_dispatch_plan.source_file_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_plan.source_file_name IS '来源文件名称';


--
-- Name: COLUMN sf_dispatch_plan.manufacturing_plan_count; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_plan.manufacturing_plan_count IS '制造作业计划数量';


--
-- Name: COLUMN sf_dispatch_plan.del_flag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_plan.del_flag IS '删除标记：0未删除，删除后写入本行自增主键值';


--
-- Name: COLUMN sf_dispatch_plan.create_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_plan.create_by IS '创建者';


--
-- Name: COLUMN sf_dispatch_plan.create_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_plan.create_user_id IS '创建人用户ID';


--
-- Name: COLUMN sf_dispatch_plan.create_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_plan.create_time IS '创建时间';


--
-- Name: COLUMN sf_dispatch_plan.update_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_plan.update_by IS '更新者';


--
-- Name: COLUMN sf_dispatch_plan.update_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_plan.update_user_id IS '更新人用户ID';


--
-- Name: COLUMN sf_dispatch_plan.update_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_plan.update_time IS '更新时间';


--
-- Name: COLUMN sf_dispatch_plan.remark; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_plan.remark IS '备注';


--
-- Name: COLUMN sf_dispatch_plan.imported_flag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_plan.imported_flag IS '成功确认导入来源：0其他来源，1导入计划';


--
-- Name: sf_dispatch_plan_detail; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sf_dispatch_plan_detail (
    detail_id bigint NOT NULL,
    plan_id bigint NOT NULL,
    job_no character varying(100) NOT NULL COLLATE public.sfjz_ai_ci,
    product_type character varying(100) COLLATE public.sfjz_ai_ci,
    production_line character varying(100) COLLATE public.sfjz_ai_ci,
    process_name character varying(100) NOT NULL COLLATE public.sfjz_ai_ci,
    process_value character varying(100) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    plan_start_date date NOT NULL,
    plan_finish_date date NOT NULL,
    witness_plan_status character varying(1) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    is_supervised smallint DEFAULT '0'::smallint NOT NULL,
    work_area character varying(100) COLLATE public.sfjz_ai_ci,
    del_flag character varying(20) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    create_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    create_user_id bigint,
    create_time timestamp(0) without time zone,
    update_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    update_user_id bigint,
    update_time timestamp(0) without time zone,
    remark character varying(500) COLLATE public.sfjz_ai_ci,
    CONSTRAINT sf_dispatch_plan_detail_is_supervised_check CHECK (((is_supervised >= 0) AND (is_supervised <= 255)))
);


--
-- Name: TABLE sf_dispatch_plan_detail; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sf_dispatch_plan_detail IS '生产调度计划制造作业明细表';


--
-- Name: COLUMN sf_dispatch_plan_detail.detail_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_plan_detail.detail_id IS '生产调度计划明细ID';


--
-- Name: COLUMN sf_dispatch_plan_detail.plan_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_plan_detail.plan_id IS '生产调度计划ID';


--
-- Name: COLUMN sf_dispatch_plan_detail.job_no; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_plan_detail.job_no IS '工号';


--
-- Name: COLUMN sf_dispatch_plan_detail.product_type; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_plan_detail.product_type IS '产品类型';


--
-- Name: COLUMN sf_dispatch_plan_detail.production_line; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_plan_detail.production_line IS '条线';


--
-- Name: COLUMN sf_dispatch_plan_detail.process_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_plan_detail.process_name IS '工序';


--
-- Name: COLUMN sf_dispatch_plan_detail.process_value; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_plan_detail.process_value IS '工序字典值';


--
-- Name: COLUMN sf_dispatch_plan_detail.plan_start_date; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_plan_detail.plan_start_date IS '计划开始日期';


--
-- Name: COLUMN sf_dispatch_plan_detail.plan_finish_date; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_plan_detail.plan_finish_date IS '计划完工日期';


--
-- Name: COLUMN sf_dispatch_plan_detail.witness_plan_status; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_plan_detail.witness_plan_status IS '厂内见证计划状态（0未关联）';


--
-- Name: COLUMN sf_dispatch_plan_detail.is_supervised; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_plan_detail.is_supervised IS '是否监造（0否 1是）';


--
-- Name: COLUMN sf_dispatch_plan_detail.work_area; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_plan_detail.work_area IS '执行工区字典值（sf_dict_data.dict_value）';


--
-- Name: COLUMN sf_dispatch_plan_detail.del_flag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_plan_detail.del_flag IS '删除标记：0未删除，删除后写入本行自增主键值';


--
-- Name: COLUMN sf_dispatch_plan_detail.create_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_plan_detail.create_by IS '创建者';


--
-- Name: COLUMN sf_dispatch_plan_detail.create_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_plan_detail.create_user_id IS '创建人用户ID';


--
-- Name: COLUMN sf_dispatch_plan_detail.create_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_plan_detail.create_time IS '创建时间';


--
-- Name: COLUMN sf_dispatch_plan_detail.update_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_plan_detail.update_by IS '更新者';


--
-- Name: COLUMN sf_dispatch_plan_detail.update_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_plan_detail.update_user_id IS '更新人用户ID';


--
-- Name: COLUMN sf_dispatch_plan_detail.update_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_plan_detail.update_time IS '更新时间';


--
-- Name: COLUMN sf_dispatch_plan_detail.remark; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dispatch_plan_detail.remark IS '备注';


--
-- Name: sf_dispatch_plan_detail_detail_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.sf_dispatch_plan_detail ALTER COLUMN detail_id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.sf_dispatch_plan_detail_detail_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: sf_dispatch_plan_plan_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.sf_dispatch_plan ALTER COLUMN plan_id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.sf_dispatch_plan_plan_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: sf_document_archive_attachment; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sf_document_archive_attachment (
    attachment_id bigint NOT NULL,
    package_id bigint NOT NULL,
    point_id bigint,
    attachment_category smallint DEFAULT '0'::smallint NOT NULL,
    original_name character varying(255) NOT NULL COLLATE public.sfjz_ai_ci,
    storage_name character varying(255) NOT NULL COLLATE public.sfjz_ai_ci,
    preview_file_name character varying(255) COLLATE public.sfjz_ai_ci,
    extension character varying(20) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    mime_type character varying(150) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    file_size numeric(20,0) DEFAULT '0'::numeric NOT NULL,
    uploaded_by_id bigint NOT NULL,
    uploaded_by_name character varying(100) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    uploaded_time timestamp(0) without time zone DEFAULT (date_trunc('second'::text, statement_timestamp()))::timestamp without time zone NOT NULL,
    upload_status smallint DEFAULT '1'::smallint NOT NULL,
    del_flag character varying(20) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    create_by character varying(64) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    create_user_id bigint,
    create_time timestamp(0) without time zone DEFAULT (date_trunc('second'::text, statement_timestamp()))::timestamp without time zone NOT NULL,
    update_by character varying(64) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    update_user_id bigint,
    update_time timestamp(0) without time zone DEFAULT (date_trunc('second'::text, statement_timestamp()))::timestamp without time zone NOT NULL,
    remark character varying(500) COLLATE public.sfjz_ai_ci,
    CONSTRAINT sf_document_archive_attachment_attachment_category_check CHECK (((attachment_category >= 0) AND (attachment_category <= 255))),
    CONSTRAINT sf_document_archive_attachment_file_size_check CHECK (((file_size >= (0)::numeric) AND (file_size <= '18446744073709551615'::numeric))),
    CONSTRAINT sf_document_archive_attachment_upload_status_check CHECK (((upload_status >= 0) AND (upload_status <= 255)))
);


--
-- Name: TABLE sf_document_archive_attachment; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sf_document_archive_attachment IS '资料归档管理-归档附件';


--
-- Name: COLUMN sf_document_archive_attachment.attachment_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_attachment.attachment_id IS '归档附件ID';


--
-- Name: COLUMN sf_document_archive_attachment.package_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_attachment.package_id IS '资料包ID';


--
-- Name: COLUMN sf_document_archive_attachment.point_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_attachment.point_id IS '见证点归档目录ID，其他资料为空';


--
-- Name: COLUMN sf_document_archive_attachment.attachment_category; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_attachment.attachment_category IS '附件分类（0见证点资料 1其他资料）';


--
-- Name: COLUMN sf_document_archive_attachment.original_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_attachment.original_name IS '原文件名';


--
-- Name: COLUMN sf_document_archive_attachment.storage_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_attachment.storage_name IS '服务端文件名';


--
-- Name: COLUMN sf_document_archive_attachment.preview_file_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_attachment.preview_file_name IS '预览文件名';


--
-- Name: COLUMN sf_document_archive_attachment.extension; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_attachment.extension IS '文件扩展名';


--
-- Name: COLUMN sf_document_archive_attachment.mime_type; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_attachment.mime_type IS 'MIME类型';


--
-- Name: COLUMN sf_document_archive_attachment.file_size; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_attachment.file_size IS '文件大小（字节）';


--
-- Name: COLUMN sf_document_archive_attachment.uploaded_by_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_attachment.uploaded_by_id IS '上传人用户ID';


--
-- Name: COLUMN sf_document_archive_attachment.uploaded_by_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_attachment.uploaded_by_name IS '上传人名称快照';


--
-- Name: COLUMN sf_document_archive_attachment.uploaded_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_attachment.uploaded_time IS '上传时间';


--
-- Name: COLUMN sf_document_archive_attachment.upload_status; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_attachment.upload_status IS '上传状态（0临时 1已绑定 2失败）';


--
-- Name: COLUMN sf_document_archive_attachment.del_flag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_attachment.del_flag IS '删除标记：0未删除，删除后写入本行自增主键值';


--
-- Name: COLUMN sf_document_archive_attachment.create_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_attachment.create_by IS '创建者';


--
-- Name: COLUMN sf_document_archive_attachment.create_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_attachment.create_user_id IS '创建人用户ID';


--
-- Name: COLUMN sf_document_archive_attachment.create_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_attachment.create_time IS '创建时间';


--
-- Name: COLUMN sf_document_archive_attachment.update_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_attachment.update_by IS '更新者';


--
-- Name: COLUMN sf_document_archive_attachment.update_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_attachment.update_user_id IS '更新人用户ID';


--
-- Name: COLUMN sf_document_archive_attachment.update_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_attachment.update_time IS '更新时间';


--
-- Name: COLUMN sf_document_archive_attachment.remark; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_attachment.remark IS '备注';


--
-- Name: sf_document_archive_attachment_attachment_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.sf_document_archive_attachment ALTER COLUMN attachment_id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.sf_document_archive_attachment_attachment_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: sf_document_archive_package; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sf_document_archive_package (
    package_id bigint NOT NULL,
    internal_plan_id bigint NOT NULL,
    job_no character varying(100) NOT NULL COLLATE public.sfjz_ai_ci,
    project_name character varying(200) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    project_type smallint DEFAULT '0'::smallint NOT NULL,
    equipment_type character varying(100) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    component_name character varying(200) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    plan_start_date date,
    plan_end_date date,
    witness_point_count bigint DEFAULT '0'::bigint NOT NULL,
    expected_file_count bigint DEFAULT '0'::bigint NOT NULL,
    uploaded_file_count bigint DEFAULT '0'::bigint NOT NULL,
    completion_rate numeric(5,2) DEFAULT 0.00 NOT NULL,
    missing_item_count bigint DEFAULT '0'::bigint NOT NULL,
    status smallint DEFAULT '0'::smallint NOT NULL,
    last_upload_time timestamp(0) without time zone,
    last_package_time timestamp(0) without time zone,
    last_export_time timestamp(0) without time zone,
    delivered_time timestamp(0) without time zone,
    delivered_by_id bigint,
    delivered_by_name character varying(100) COLLATE public.sfjz_ai_ci,
    del_flag character varying(20) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    create_by character varying(64) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    create_user_id bigint,
    create_time timestamp(0) without time zone DEFAULT (date_trunc('second'::text, statement_timestamp()))::timestamp without time zone NOT NULL,
    update_by character varying(64) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    update_user_id bigint,
    update_time timestamp(0) without time zone DEFAULT (date_trunc('second'::text, statement_timestamp()))::timestamp without time zone NOT NULL,
    remark character varying(500) COLLATE public.sfjz_ai_ci,
    CONSTRAINT sf_document_archive_package_expected_file_count_check CHECK (((expected_file_count >= 0) AND (expected_file_count <= '4294967295'::bigint))),
    CONSTRAINT sf_document_archive_package_missing_item_count_check CHECK (((missing_item_count >= 0) AND (missing_item_count <= '4294967295'::bigint))),
    CONSTRAINT sf_document_archive_package_project_type_check CHECK (((project_type >= 0) AND (project_type <= 255))),
    CONSTRAINT sf_document_archive_package_status_check CHECK (((status >= 0) AND (status <= 255))),
    CONSTRAINT sf_document_archive_package_uploaded_file_count_check CHECK (((uploaded_file_count >= 0) AND (uploaded_file_count <= '4294967295'::bigint))),
    CONSTRAINT sf_document_archive_package_witness_point_count_check CHECK (((witness_point_count >= 0) AND (witness_point_count <= '4294967295'::bigint)))
);


--
-- Name: TABLE sf_document_archive_package; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sf_document_archive_package IS '资料归档管理-资料包';


--
-- Name: COLUMN sf_document_archive_package.package_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_package.package_id IS '资料包ID';


--
-- Name: COLUMN sf_document_archive_package.internal_plan_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_package.internal_plan_id IS '来源厂内见证计划ID';


--
-- Name: COLUMN sf_document_archive_package.job_no; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_package.job_no IS '工号';


--
-- Name: COLUMN sf_document_archive_package.project_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_package.project_name IS '项目名称快照';


--
-- Name: COLUMN sf_document_archive_package.project_type; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_package.project_type IS '项目类型（0常规 1核电）';


--
-- Name: COLUMN sf_document_archive_package.equipment_type; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_package.equipment_type IS '设备类型值或名称快照';


--
-- Name: COLUMN sf_document_archive_package.component_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_package.component_name IS '部件名称快照';


--
-- Name: COLUMN sf_document_archive_package.plan_start_date; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_package.plan_start_date IS '见证计划开始日期';


--
-- Name: COLUMN sf_document_archive_package.plan_end_date; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_package.plan_end_date IS '见证计划结束日期';


--
-- Name: COLUMN sf_document_archive_package.witness_point_count; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_package.witness_point_count IS '应归档见证点数';


--
-- Name: COLUMN sf_document_archive_package.expected_file_count; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_package.expected_file_count IS '应上传资料数';


--
-- Name: COLUMN sf_document_archive_package.uploaded_file_count; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_package.uploaded_file_count IS '已上传资料数';


--
-- Name: COLUMN sf_document_archive_package.completion_rate; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_package.completion_rate IS '完成度百分比';


--
-- Name: COLUMN sf_document_archive_package.missing_item_count; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_package.missing_item_count IS '待上传项数量';


--
-- Name: COLUMN sf_document_archive_package.status; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_package.status IS '资料包状态（0归档中 1已完成 2已交付）';


--
-- Name: COLUMN sf_document_archive_package.last_upload_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_package.last_upload_time IS '最近上传时间';


--
-- Name: COLUMN sf_document_archive_package.last_package_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_package.last_package_time IS '最近打包下载时间';


--
-- Name: COLUMN sf_document_archive_package.last_export_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_package.last_export_time IS '最近清单导出时间';


--
-- Name: COLUMN sf_document_archive_package.delivered_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_package.delivered_time IS '交付时间';


--
-- Name: COLUMN sf_document_archive_package.delivered_by_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_package.delivered_by_id IS '交付人用户ID';


--
-- Name: COLUMN sf_document_archive_package.delivered_by_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_package.delivered_by_name IS '交付人名称快照';


--
-- Name: COLUMN sf_document_archive_package.del_flag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_package.del_flag IS '删除标记：0未删除，删除后写入本行自增主键值';


--
-- Name: COLUMN sf_document_archive_package.create_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_package.create_by IS '创建者';


--
-- Name: COLUMN sf_document_archive_package.create_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_package.create_user_id IS '创建人用户ID';


--
-- Name: COLUMN sf_document_archive_package.create_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_package.create_time IS '创建时间';


--
-- Name: COLUMN sf_document_archive_package.update_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_package.update_by IS '更新者';


--
-- Name: COLUMN sf_document_archive_package.update_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_package.update_user_id IS '更新人用户ID';


--
-- Name: COLUMN sf_document_archive_package.update_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_package.update_time IS '更新时间';


--
-- Name: COLUMN sf_document_archive_package.remark; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_package.remark IS '备注';


--
-- Name: sf_document_archive_package_package_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.sf_document_archive_package ALTER COLUMN package_id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.sf_document_archive_package_package_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: sf_document_archive_point; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sf_document_archive_point (
    point_id bigint NOT NULL,
    package_id bigint NOT NULL,
    internal_plan_id bigint NOT NULL,
    witness_point_code character varying(100) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    witness_point_name character varying(200) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    witness_point_type character varying(10) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    source_point_name character varying(255) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    plan_process character varying(100) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    planned_witness_date date,
    expected_file_count bigint DEFAULT '1'::bigint NOT NULL,
    uploaded_file_count bigint DEFAULT '0'::bigint NOT NULL,
    missing_item_note character varying(500) COLLATE public.sfjz_ai_ci,
    sort_order bigint DEFAULT '0'::bigint NOT NULL,
    status smallint DEFAULT '0'::smallint NOT NULL,
    del_flag character varying(20) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    create_by character varying(64) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    create_user_id bigint,
    create_time timestamp(0) without time zone DEFAULT (date_trunc('second'::text, statement_timestamp()))::timestamp without time zone NOT NULL,
    update_by character varying(64) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    update_user_id bigint,
    update_time timestamp(0) without time zone DEFAULT (date_trunc('second'::text, statement_timestamp()))::timestamp without time zone NOT NULL,
    remark character varying(500) COLLATE public.sfjz_ai_ci,
    CONSTRAINT sf_document_archive_point_expected_file_count_check CHECK (((expected_file_count >= 0) AND (expected_file_count <= '4294967295'::bigint))),
    CONSTRAINT sf_document_archive_point_sort_order_check CHECK (((sort_order >= 0) AND (sort_order <= '4294967295'::bigint))),
    CONSTRAINT sf_document_archive_point_status_check CHECK (((status >= 0) AND (status <= 255))),
    CONSTRAINT sf_document_archive_point_uploaded_file_count_check CHECK (((uploaded_file_count >= 0) AND (uploaded_file_count <= '4294967295'::bigint)))
);


--
-- Name: TABLE sf_document_archive_point; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sf_document_archive_point IS '资料归档管理-见证点目录';


--
-- Name: COLUMN sf_document_archive_point.point_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_point.point_id IS '见证点归档目录ID';


--
-- Name: COLUMN sf_document_archive_point.package_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_point.package_id IS '资料包ID';


--
-- Name: COLUMN sf_document_archive_point.internal_plan_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_point.internal_plan_id IS '来源厂内见证计划ID';


--
-- Name: COLUMN sf_document_archive_point.witness_point_code; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_point.witness_point_code IS '见证点编码或字典值快照';


--
-- Name: COLUMN sf_document_archive_point.witness_point_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_point.witness_point_name IS '见证点名称快照';


--
-- Name: COLUMN sf_document_archive_point.witness_point_type; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_point.witness_point_type IS '核电来源控制点串快照（如HWW、H-W、WH）';


--
-- Name: COLUMN sf_document_archive_point.source_point_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_point.source_point_name IS '客户来源快照';


--
-- Name: COLUMN sf_document_archive_point.plan_process; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_point.plan_process IS '工序快照';


--
-- Name: COLUMN sf_document_archive_point.planned_witness_date; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_point.planned_witness_date IS '计划见证日期';


--
-- Name: COLUMN sf_document_archive_point.expected_file_count; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_point.expected_file_count IS '预期资料数';


--
-- Name: COLUMN sf_document_archive_point.uploaded_file_count; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_point.uploaded_file_count IS '已上传资料数';


--
-- Name: COLUMN sf_document_archive_point.missing_item_note; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_point.missing_item_note IS '缺失资料说明';


--
-- Name: COLUMN sf_document_archive_point.sort_order; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_point.sort_order IS '排序';


--
-- Name: COLUMN sf_document_archive_point.status; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_point.status IS '目录状态（0待上传 1部分上传 2已完成）';


--
-- Name: COLUMN sf_document_archive_point.del_flag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_point.del_flag IS '删除标记：0未删除，删除后写入本行自增主键值';


--
-- Name: COLUMN sf_document_archive_point.create_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_point.create_by IS '创建者';


--
-- Name: COLUMN sf_document_archive_point.create_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_point.create_user_id IS '创建人用户ID';


--
-- Name: COLUMN sf_document_archive_point.create_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_point.create_time IS '创建时间';


--
-- Name: COLUMN sf_document_archive_point.update_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_point.update_by IS '更新者';


--
-- Name: COLUMN sf_document_archive_point.update_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_point.update_user_id IS '更新人用户ID';


--
-- Name: COLUMN sf_document_archive_point.update_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_point.update_time IS '更新时间';


--
-- Name: COLUMN sf_document_archive_point.remark; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_document_archive_point.remark IS '备注';


--
-- Name: sf_document_archive_point_point_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.sf_document_archive_point ALTER COLUMN point_id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.sf_document_archive_point_point_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: sf_dqt_upload_record; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sf_dqt_upload_record (
    upload_id bigint NOT NULL,
    external_supervisor_name character varying(100) NOT NULL COLLATE public.sfjz_ai_ci,
    source_project_name character varying(200) NOT NULL COLLATE public.sfjz_ai_ci,
    problem_description text NOT NULL COLLATE public.sfjz_ai_ci,
    main_document_json text NOT NULL COLLATE public.sfjz_ai_ci,
    process_status smallint DEFAULT '0'::smallint NOT NULL,
    uploader_user_id bigint NOT NULL,
    uploader_name character varying(100) NOT NULL COLLATE public.sfjz_ai_ci,
    revision bigint DEFAULT '0'::bigint NOT NULL,
    del_flag character varying(20) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    remark character varying(500) COLLATE public.sfjz_ai_ci,
    ignore_reason character varying(500) COLLATE public.sfjz_ai_ci,
    create_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    create_user_id bigint,
    create_time timestamp(0) without time zone,
    update_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    update_user_id bigint,
    update_time timestamp(0) without time zone,
    CONSTRAINT sf_dqt_upload_record_process_status_check CHECK (((process_status >= 0) AND (process_status <= 255))),
    CONSTRAINT sf_dqt_upload_record_revision_check CHECK (((revision >= 0) AND (revision <= '4294967295'::bigint)))
);


--
-- Name: TABLE sf_dqt_upload_record; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sf_dqt_upload_record IS '电气通上传记录';


--
-- Name: COLUMN sf_dqt_upload_record.upload_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dqt_upload_record.upload_id IS '电气通上传记录ID';


--
-- Name: COLUMN sf_dqt_upload_record.external_supervisor_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dqt_upload_record.external_supervisor_name IS '外部监理名';


--
-- Name: COLUMN sf_dqt_upload_record.source_project_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dqt_upload_record.source_project_name IS '来源项目名称原始文本';


--
-- Name: COLUMN sf_dqt_upload_record.problem_description; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dqt_upload_record.problem_description IS '问题说明';


--
-- Name: COLUMN sf_dqt_upload_record.main_document_json; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dqt_upload_record.main_document_json IS '唯一联系单主文档元数据JSON';


--
-- Name: COLUMN sf_dqt_upload_record.process_status; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dqt_upload_record.process_status IS '处理状态（0待处理 1已创建内部单 2已关联已有单 3已忽略）';


--
-- Name: COLUMN sf_dqt_upload_record.uploader_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dqt_upload_record.uploader_user_id IS '上传人用户ID';


--
-- Name: COLUMN sf_dqt_upload_record.uploader_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dqt_upload_record.uploader_name IS '上传人名称快照';


--
-- Name: COLUMN sf_dqt_upload_record.revision; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dqt_upload_record.revision IS '乐观并发版本号';


--
-- Name: COLUMN sf_dqt_upload_record.del_flag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dqt_upload_record.del_flag IS '删除标记：0未删除，删除后写入本行自增主键值';


--
-- Name: COLUMN sf_dqt_upload_record.remark; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dqt_upload_record.remark IS '备注';


--
-- Name: COLUMN sf_dqt_upload_record.ignore_reason; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dqt_upload_record.ignore_reason IS '忽略原因';


--
-- Name: COLUMN sf_dqt_upload_record.create_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dqt_upload_record.create_by IS '创建者';


--
-- Name: COLUMN sf_dqt_upload_record.create_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dqt_upload_record.create_user_id IS '创建人用户ID';


--
-- Name: COLUMN sf_dqt_upload_record.create_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dqt_upload_record.create_time IS '上传时间';


--
-- Name: COLUMN sf_dqt_upload_record.update_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dqt_upload_record.update_by IS '更新者';


--
-- Name: COLUMN sf_dqt_upload_record.update_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dqt_upload_record.update_user_id IS '更新人用户ID';


--
-- Name: COLUMN sf_dqt_upload_record.update_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_dqt_upload_record.update_time IS '更新时间';


--
-- Name: sf_dqt_upload_record_upload_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.sf_dqt_upload_record ALTER COLUMN upload_id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.sf_dqt_upload_record_upload_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: sf_internal_witness_plan; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sf_internal_witness_plan (
    plan_id bigint NOT NULL,
    source_type smallint DEFAULT '2'::smallint NOT NULL,
    source_plan_id bigint,
    source_detail_id bigint,
    source_row_key character varying(100) COLLATE public.sfjz_ai_ci,
    template_id bigint,
    workflow_instance_id bigint,
    active_key character varying(64) COLLATE public.sfjz_ai_ci,
    job_no character varying(100) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    capacity_mw bigint,
    project_name character varying(100) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    product_type character varying(100) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    plan_basis smallint,
    component_name character varying(100) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    planned_witness_date date,
    notice_work_days integer DEFAULT 0 NOT NULL,
    notice_date date,
    owner_user_id bigint,
    owner_name character varying(64) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    plan_status smallint DEFAULT '0'::smallint NOT NULL,
    is_ab smallint DEFAULT '0'::smallint NOT NULL,
    is_nuclear smallint DEFAULT '0'::smallint NOT NULL,
    match_offset integer DEFAULT 0 NOT NULL,
    online_flow_flag smallint DEFAULT '1'::smallint NOT NULL,
    responsible_area_json text COLLATE public.sfjz_ai_ci,
    reason character varying(500) COLLATE public.sfjz_ai_ci,
    serial_no character varying(100) COLLATE public.sfjz_ai_ci,
    witness_notice_date date,
    linked_notice_no character varying(255) COLLATE public.sfjz_ai_ci,
    linked_work_order_no character varying(255) COLLATE public.sfjz_ai_ci,
    attachment_json text COLLATE public.sfjz_ai_ci,
    match_status smallint DEFAULT '0'::smallint NOT NULL,
    del_flag character varying(20) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    create_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    create_user_id bigint,
    create_time timestamp(0) without time zone,
    update_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    update_user_id bigint,
    update_time timestamp(0) without time zone,
    remark character varying(500) COLLATE public.sfjz_ai_ci,
    work_area_value character varying(100) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    work_area_name character varying(100) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    plan_process_value character varying(100) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    plan_process_name character varying(255) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    witness_point_value character varying(100) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    witness_point_name character varying(255) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    witness_point_type character varying(10) DEFAULT 'W'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    source_point_name character varying(255) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    batch_id character(36) DEFAULT NULL::bpchar,
    CONSTRAINT sf_internal_witness_plan_capacity_mw_check CHECK (((capacity_mw >= 0) AND (capacity_mw <= '4294967295'::bigint))),
    CONSTRAINT sf_internal_witness_plan_is_ab_check CHECK (((is_ab >= 0) AND (is_ab <= 255))),
    CONSTRAINT sf_internal_witness_plan_is_nuclear_check CHECK (((is_nuclear >= 0) AND (is_nuclear <= 255))),
    CONSTRAINT sf_internal_witness_plan_match_status_check CHECK (((match_status >= 0) AND (match_status <= 255))),
    CONSTRAINT sf_internal_witness_plan_online_flow_flag_check CHECK (((online_flow_flag >= 0) AND (online_flow_flag <= 255))),
    CONSTRAINT sf_internal_witness_plan_plan_basis_check CHECK (((plan_basis >= 0) AND (plan_basis <= 255))),
    CONSTRAINT sf_internal_witness_plan_plan_status_check CHECK (((plan_status >= 0) AND (plan_status <= 255))),
    CONSTRAINT sf_internal_witness_plan_source_type_check CHECK (((source_type >= 0) AND (source_type <= 255)))
);


--
-- Name: TABLE sf_internal_witness_plan; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sf_internal_witness_plan IS '厂内见证计划';


--
-- Name: COLUMN sf_internal_witness_plan.plan_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.plan_id IS '厂内见证计划ID';


--
-- Name: COLUMN sf_internal_witness_plan.source_type; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.source_type IS '来源类型（0核电计划 1调度计划 2手工建点）';


--
-- Name: COLUMN sf_internal_witness_plan.source_plan_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.source_plan_id IS '来源计划ID';


--
-- Name: COLUMN sf_internal_witness_plan.source_detail_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.source_detail_id IS '来源明细ID，调度计划明细使用';


--
-- Name: COLUMN sf_internal_witness_plan.source_row_key; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.source_row_key IS '核电质量计划JSON明细行标识';


--
-- Name: COLUMN sf_internal_witness_plan.template_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.template_id IS '见证点模板ID';


--
-- Name: COLUMN sf_internal_witness_plan.workflow_instance_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.workflow_instance_id IS '通用流程实例ID';


--
-- Name: COLUMN sf_internal_witness_plan.active_key; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.active_key IS '未删除数据唯一键，删除时置空';


--
-- Name: COLUMN sf_internal_witness_plan.job_no; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.job_no IS '工号';


--
-- Name: COLUMN sf_internal_witness_plan.capacity_mw; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.capacity_mw IS '容量值（MW），由工号规则生成';


--
-- Name: COLUMN sf_internal_witness_plan.project_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.project_name IS '项目';


--
-- Name: COLUMN sf_internal_witness_plan.product_type; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.product_type IS '产品类型快照';


--
-- Name: COLUMN sf_internal_witness_plan.plan_basis; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.plan_basis IS '签订情况（取监造协议agreement_status：0监造协议已签订 1监造协议待签订 2监造协议洽谈中 3无监造 4核电MQCP 5项目MPP由服务事业部负责 6预投工号事业部负责）';


--
-- Name: COLUMN sf_internal_witness_plan.component_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.component_name IS '部件名称';


--
-- Name: COLUMN sf_internal_witness_plan.planned_witness_date; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.planned_witness_date IS '计划见证日期';


--
-- Name: COLUMN sf_internal_witness_plan.notice_work_days; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.notice_work_days IS '提前通知工作日';


--
-- Name: COLUMN sf_internal_witness_plan.notice_date; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.notice_date IS '提前通知时间';


--
-- Name: COLUMN sf_internal_witness_plan.owner_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.owner_user_id IS '负责人用户ID';


--
-- Name: COLUMN sf_internal_witness_plan.owner_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.owner_name IS '负责人姓名快照';


--
-- Name: COLUMN sf_internal_witness_plan.plan_status; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.plan_status IS '计划状态（0待下达 1历史确认节点〔仅旧实例〕 2待发通知单 3待执行 4执行中 5见证通知已完成 6历史已取消〔兼容隐藏〕 7手工关闭）';


--
-- Name: COLUMN sf_internal_witness_plan.is_ab; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.is_ab IS '是否AB类（0否 1是）';


--
-- Name: COLUMN sf_internal_witness_plan.is_nuclear; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.is_nuclear IS '是否核电（0否 1是）';


--
-- Name: COLUMN sf_internal_witness_plan.match_offset; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.match_offset IS '匹配修正天数';


--
-- Name: COLUMN sf_internal_witness_plan.online_flow_flag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.online_flow_flag IS '启动网上见证流程（0否 1是）';


--
-- Name: COLUMN sf_internal_witness_plan.responsible_area_json; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.responsible_area_json IS '责任工区/处室JSON';


--
-- Name: COLUMN sf_internal_witness_plan.reason; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.reason IS '原因';


--
-- Name: COLUMN sf_internal_witness_plan.serial_no; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.serial_no IS '关联信息：序号';


--
-- Name: COLUMN sf_internal_witness_plan.witness_notice_date; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.witness_notice_date IS '关联信息：见证通知日期';


--
-- Name: COLUMN sf_internal_witness_plan.linked_notice_no; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.linked_notice_no IS '关联通知单';


--
-- Name: COLUMN sf_internal_witness_plan.linked_work_order_no; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.linked_work_order_no IS '关联工作联系单';


--
-- Name: COLUMN sf_internal_witness_plan.attachment_json; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.attachment_json IS '附件JSON';


--
-- Name: COLUMN sf_internal_witness_plan.match_status; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.match_status IS '计划匹配状态（0未匹配 1已匹配 2手工建点）';


--
-- Name: COLUMN sf_internal_witness_plan.del_flag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.del_flag IS '删除标记：0未删除，删除后写入本行自增主键值';


--
-- Name: COLUMN sf_internal_witness_plan.create_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.create_by IS '创建者';


--
-- Name: COLUMN sf_internal_witness_plan.create_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.create_user_id IS '创建人用户ID';


--
-- Name: COLUMN sf_internal_witness_plan.create_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.create_time IS '创建时间';


--
-- Name: COLUMN sf_internal_witness_plan.update_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.update_by IS '更新者';


--
-- Name: COLUMN sf_internal_witness_plan.update_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.update_user_id IS '更新人用户ID';


--
-- Name: COLUMN sf_internal_witness_plan.update_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.update_time IS '更新时间';


--
-- Name: COLUMN sf_internal_witness_plan.remark; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.remark IS '备注';


--
-- Name: COLUMN sf_internal_witness_plan.work_area_value; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.work_area_value IS '工区字典值';


--
-- Name: COLUMN sf_internal_witness_plan.work_area_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.work_area_name IS '工区名称快照';


--
-- Name: COLUMN sf_internal_witness_plan.plan_process_value; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.plan_process_value IS '作业计划工序字典值';


--
-- Name: COLUMN sf_internal_witness_plan.plan_process_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.plan_process_name IS '作业计划工序名称快照';


--
-- Name: COLUMN sf_internal_witness_plan.witness_point_value; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.witness_point_value IS '见证点字典值';


--
-- Name: COLUMN sf_internal_witness_plan.witness_point_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.witness_point_name IS '见证点名称快照';


--
-- Name: COLUMN sf_internal_witness_plan.witness_point_type; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.witness_point_type IS '见证类型：默认W；W/H/R可手工维护；核电/监造协议来源允许保留带入值';


--
-- Name: COLUMN sf_internal_witness_plan.source_point_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.source_point_name IS '客户来源代码，如B、C、II';


--
-- Name: COLUMN sf_internal_witness_plan.batch_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_internal_witness_plan.batch_id IS '厂内见证计划固定下达批次UUID，空值为非批量计划';


--
-- Name: sf_internal_witness_plan_plan_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.sf_internal_witness_plan ALTER COLUMN plan_id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.sf_internal_witness_plan_plan_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: sf_kb_attachment; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sf_kb_attachment (
    attachment_id bigint NOT NULL,
    document_id bigint,
    original_name character varying(100) NOT NULL COLLATE public.sfjz_ai_ci,
    storage_name character varying(100) NOT NULL COLLATE public.sfjz_ai_ci,
    physical_path character varying(500) NOT NULL COLLATE public.sfjz_ai_ci,
    extension character varying(16) NOT NULL COLLATE public.sfjz_ai_ci,
    mime_type character varying(150) NOT NULL COLLATE public.sfjz_ai_ci,
    file_size numeric(20,0) NOT NULL,
    description character varying(500) COLLATE public.sfjz_ai_ci,
    bind_status smallint DEFAULT '0'::smallint NOT NULL,
    uploaded_by_id bigint NOT NULL,
    uploaded_by_name character varying(100) NOT NULL COLLATE public.sfjz_ai_ci,
    del_flag character varying(20) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    create_by character varying(64) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    create_user_id bigint,
    create_time timestamp(0) without time zone DEFAULT (date_trunc('second'::text, statement_timestamp()))::timestamp without time zone NOT NULL,
    update_by character varying(64) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    update_user_id bigint,
    update_time timestamp(0) without time zone,
    CONSTRAINT sf_kb_attachment_bind_status_check CHECK (((bind_status >= 0) AND (bind_status <= 255))),
    CONSTRAINT sf_kb_attachment_file_size_check CHECK (((file_size >= (0)::numeric) AND (file_size <= '18446744073709551615'::numeric)))
);


--
-- Name: TABLE sf_kb_attachment; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sf_kb_attachment IS '知识库私有附件对象';


--
-- Name: COLUMN sf_kb_attachment.attachment_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_attachment.attachment_id IS '附件稳定ID';


--
-- Name: COLUMN sf_kb_attachment.document_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_attachment.document_id IS '绑定知识文档ID，临时态为空';


--
-- Name: COLUMN sf_kb_attachment.original_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_attachment.original_name IS '原始文件名';


--
-- Name: COLUMN sf_kb_attachment.storage_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_attachment.storage_name IS 'UUID服务器文件名';


--
-- Name: COLUMN sf_kb_attachment.physical_path; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_attachment.physical_path IS '知识库私有根目录相对路径';


--
-- Name: COLUMN sf_kb_attachment.extension; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_attachment.extension IS '服务端校验扩展名';


--
-- Name: COLUMN sf_kb_attachment.mime_type; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_attachment.mime_type IS '服务端规范化MIME';


--
-- Name: COLUMN sf_kb_attachment.file_size; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_attachment.file_size IS '服务端真实文件大小';


--
-- Name: COLUMN sf_kb_attachment.description; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_attachment.description IS '附件说明';


--
-- Name: COLUMN sf_kb_attachment.bind_status; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_attachment.bind_status IS '0未绑定临时文件 1已绑定业务附件';


--
-- Name: COLUMN sf_kb_attachment.uploaded_by_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_attachment.uploaded_by_id IS '上传用户ID';


--
-- Name: COLUMN sf_kb_attachment.uploaded_by_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_attachment.uploaded_by_name IS '上传人名称快照';


--
-- Name: COLUMN sf_kb_attachment.del_flag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_attachment.del_flag IS '删除标记：0未删除，删除后写入本行自增主键值';


--
-- Name: COLUMN sf_kb_attachment.create_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_attachment.create_by IS '上传账号';


--
-- Name: COLUMN sf_kb_attachment.create_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_attachment.create_user_id IS '创建人用户ID';


--
-- Name: COLUMN sf_kb_attachment.create_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_attachment.create_time IS '上传时间';


--
-- Name: COLUMN sf_kb_attachment.update_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_attachment.update_by IS '更新账号';


--
-- Name: COLUMN sf_kb_attachment.update_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_attachment.update_user_id IS '更新人用户ID';


--
-- Name: COLUMN sf_kb_attachment.update_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_attachment.update_time IS '更新时间';


--
-- Name: sf_kb_attachment_access_audit; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sf_kb_attachment_access_audit (
    audit_id bigint NOT NULL,
    document_id bigint NOT NULL,
    revision_no bigint,
    attachment_id bigint NOT NULL,
    operator_id bigint NOT NULL,
    operator_name character varying(100) NOT NULL COLLATE public.sfjz_ai_ci,
    operation_type smallint NOT NULL,
    result_code smallint NOT NULL,
    result_message character varying(500) COLLATE public.sfjz_ai_ci,
    operate_time timestamp(0) without time zone DEFAULT (date_trunc('second'::text, statement_timestamp()))::timestamp without time zone NOT NULL,
    CONSTRAINT sf_kb_attachment_access_audit_operation_type_check CHECK (((operation_type >= 0) AND (operation_type <= 255))),
    CONSTRAINT sf_kb_attachment_access_audit_result_code_check CHECK (((result_code >= 0) AND (result_code <= 255))),
    CONSTRAINT sf_kb_attachment_access_audit_revision_no_check CHECK (((revision_no >= 0) AND (revision_no <= '4294967295'::bigint)))
);


--
-- Name: TABLE sf_kb_attachment_access_audit; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sf_kb_attachment_access_audit IS '知识库附件访问审计';


--
-- Name: COLUMN sf_kb_attachment_access_audit.audit_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_attachment_access_audit.audit_id IS '审计ID';


--
-- Name: COLUMN sf_kb_attachment_access_audit.document_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_attachment_access_audit.document_id IS '知识文档ID';


--
-- Name: COLUMN sf_kb_attachment_access_audit.revision_no; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_attachment_access_audit.revision_no IS '历史修订序号，当前附件为空';


--
-- Name: COLUMN sf_kb_attachment_access_audit.attachment_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_attachment_access_audit.attachment_id IS '附件ID';


--
-- Name: COLUMN sf_kb_attachment_access_audit.operator_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_attachment_access_audit.operator_id IS '操作用户ID';


--
-- Name: COLUMN sf_kb_attachment_access_audit.operator_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_attachment_access_audit.operator_name IS '操作人名称快照';


--
-- Name: COLUMN sf_kb_attachment_access_audit.operation_type; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_attachment_access_audit.operation_type IS '0预览 1下载';


--
-- Name: COLUMN sf_kb_attachment_access_audit.result_code; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_attachment_access_audit.result_code IS '0成功 1失败';


--
-- Name: COLUMN sf_kb_attachment_access_audit.result_message; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_attachment_access_audit.result_message IS '结果说明';


--
-- Name: COLUMN sf_kb_attachment_access_audit.operate_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_attachment_access_audit.operate_time IS '操作时间';


--
-- Name: sf_kb_attachment_access_audit_audit_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.sf_kb_attachment_access_audit ALTER COLUMN audit_id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.sf_kb_attachment_access_audit_audit_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: sf_kb_attachment_attachment_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.sf_kb_attachment ALTER COLUMN attachment_id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.sf_kb_attachment_attachment_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: sf_kb_document; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sf_kb_document (
    document_id bigint NOT NULL,
    document_no character varying(32) NOT NULL COLLATE public.sfjz_ai_ci,
    title character varying(200) NOT NULL COLLATE public.sfjz_ai_ci,
    document_type_value character varying(32) NOT NULL COLLATE public.sfjz_ai_ci,
    document_type_label character varying(100) NOT NULL COLLATE public.sfjz_ai_ci,
    business_version character varying(50) NOT NULL COLLATE public.sfjz_ai_ci,
    dept_id bigint,
    dept_name character varying(100) COLLATE public.sfjz_ai_ci,
    publish_date date NOT NULL,
    summary text NOT NULL COLLATE public.sfjz_ai_ci,
    content text COLLATE public.sfjz_ai_ci,
    product_type character varying(100) COLLATE public.sfjz_ai_ci,
    job_no character varying(100) COLLATE public.sfjz_ai_ci,
    witness_point character varying(100) COLLATE public.sfjz_ai_ci,
    work_area character varying(100) COLLATE public.sfjz_ai_ci,
    component_name character varying(200) COLLATE public.sfjz_ai_ci,
    rca_report_id bigint,
    rca_no character varying(64) COLLATE public.sfjz_ai_ci,
    rca_status character varying(32) COLLATE public.sfjz_ai_ci,
    current_revision_no bigint DEFAULT '1'::bigint NOT NULL,
    view_count numeric(20,0) DEFAULT '0'::numeric NOT NULL,
    author_id bigint NOT NULL,
    author_name character varying(100) NOT NULL COLLATE public.sfjz_ai_ci,
    last_modified_by_id bigint NOT NULL,
    last_modified_by_name character varying(100) NOT NULL COLLATE public.sfjz_ai_ci,
    del_flag character varying(20) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    deleted_by_id bigint,
    deleted_by_name character varying(100) COLLATE public.sfjz_ai_ci,
    delete_reason character varying(500) COLLATE public.sfjz_ai_ci,
    deleted_time timestamp(0) without time zone,
    create_by character varying(64) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    create_user_id bigint,
    create_time timestamp(0) without time zone DEFAULT (date_trunc('second'::text, statement_timestamp()))::timestamp without time zone NOT NULL,
    update_by character varying(64) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    update_user_id bigint,
    update_time timestamp(0) without time zone DEFAULT (date_trunc('second'::text, statement_timestamp()))::timestamp without time zone NOT NULL,
    plan_process character varying(100),
    CONSTRAINT sf_kb_document_current_revision_no_check CHECK (((current_revision_no >= 0) AND (current_revision_no <= '4294967295'::bigint))),
    CONSTRAINT sf_kb_document_view_count_check CHECK (((view_count >= (0)::numeric) AND (view_count <= '18446744073709551615'::numeric)))
);


--
-- Name: TABLE sf_kb_document; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sf_kb_document IS '知识文档当前态';


--
-- Name: COLUMN sf_kb_document.document_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document.document_id IS '知识文档ID';


--
-- Name: COLUMN sf_kb_document.document_no; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document.document_no IS '永久文档编号';


--
-- Name: COLUMN sf_kb_document.title; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document.title IS '标题';


--
-- Name: COLUMN sf_kb_document.document_type_value; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document.document_type_value IS '文档类型字典值';


--
-- Name: COLUMN sf_kb_document.document_type_label; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document.document_type_label IS '文档类型历史标签快照';


--
-- Name: COLUMN sf_kb_document.business_version; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document.business_version IS '用户维护业务版本号';


--
-- Name: COLUMN sf_kb_document.dept_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document.dept_id IS '所属部门ID，仅用于归属展示';


--
-- Name: COLUMN sf_kb_document.dept_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document.dept_name IS '所属部门名称快照';


--
-- Name: COLUMN sf_kb_document.publish_date; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document.publish_date IS '发布日期';


--
-- Name: COLUMN sf_kb_document.summary; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document.summary IS '摘要';


--
-- Name: COLUMN sf_kb_document.content; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document.content IS 'Markdown正文';


--
-- Name: COLUMN sf_kb_document.product_type; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document.product_type IS '产品类型展示值';


--
-- Name: COLUMN sf_kb_document.job_no; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document.job_no IS '工号';


--
-- Name: COLUMN sf_kb_document.witness_point; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document.witness_point IS '见证点';


--
-- Name: COLUMN sf_kb_document.work_area; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document.work_area IS '工区';


--
-- Name: COLUMN sf_kb_document.component_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document.component_name IS '部件名称';


--
-- Name: COLUMN sf_kb_document.rca_report_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document.rca_report_id IS '来源RCA稳定ID';


--
-- Name: COLUMN sf_kb_document.rca_no; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document.rca_no IS '来源RCA编号快照';


--
-- Name: COLUMN sf_kb_document.rca_status; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document.rca_status IS '来源RCA状态快照';


--
-- Name: COLUMN sf_kb_document.current_revision_no; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document.current_revision_no IS '当前系统修订序号兼并发令牌';


--
-- Name: COLUMN sf_kb_document.view_count; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document.view_count IS '累计有效打开次数';


--
-- Name: COLUMN sf_kb_document.author_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document.author_id IS '固定作者用户ID';


--
-- Name: COLUMN sf_kb_document.author_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document.author_name IS '固定作者名称快照';


--
-- Name: COLUMN sf_kb_document.last_modified_by_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document.last_modified_by_id IS '最近修改用户ID';


--
-- Name: COLUMN sf_kb_document.last_modified_by_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document.last_modified_by_name IS '最近修改人名称快照';


--
-- Name: COLUMN sf_kb_document.del_flag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document.del_flag IS '删除标记：0未删除，删除后写入本行自增主键值';


--
-- Name: COLUMN sf_kb_document.deleted_by_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document.deleted_by_id IS '删除人ID';


--
-- Name: COLUMN sf_kb_document.deleted_by_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document.deleted_by_name IS '删除人名称快照';


--
-- Name: COLUMN sf_kb_document.delete_reason; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document.delete_reason IS '删除原因';


--
-- Name: COLUMN sf_kb_document.deleted_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document.deleted_time IS '删除时间';


--
-- Name: COLUMN sf_kb_document.create_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document.create_by IS '创建账号';


--
-- Name: COLUMN sf_kb_document.create_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document.create_user_id IS '创建人用户ID';


--
-- Name: COLUMN sf_kb_document.create_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document.create_time IS '创建时间';


--
-- Name: COLUMN sf_kb_document.update_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document.update_by IS '更新账号';


--
-- Name: COLUMN sf_kb_document.update_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document.update_user_id IS '更新人用户ID';


--
-- Name: COLUMN sf_kb_document.update_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document.update_time IS '更新时间';


--
-- Name: COLUMN sf_kb_document.plan_process; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document.plan_process IS '见证工序名称或字典值';


--
-- Name: sf_kb_document_document_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.sf_kb_document ALTER COLUMN document_id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.sf_kb_document_document_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: sf_kb_document_revision; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sf_kb_document_revision (
    revision_id bigint NOT NULL,
    document_id bigint NOT NULL,
    revision_no bigint NOT NULL,
    business_version character varying(50) NOT NULL COLLATE public.sfjz_ai_ci,
    snapshot_json text NOT NULL COLLATE public.sfjz_ai_ci,
    diff_summary character varying(1000) NOT NULL COLLATE public.sfjz_ai_ci,
    change_note character varying(500) COLLATE public.sfjz_ai_ci,
    revised_by_id bigint NOT NULL,
    revised_by_name character varying(100) NOT NULL COLLATE public.sfjz_ai_ci,
    create_by character varying(64) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    create_user_id bigint,
    create_time timestamp(0) without time zone DEFAULT (date_trunc('second'::text, statement_timestamp()))::timestamp without time zone NOT NULL,
    del_flag character varying(20) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    CONSTRAINT sf_kb_document_revision_revision_no_check CHECK (((revision_no >= 0) AND (revision_no <= '4294967295'::bigint)))
);


--
-- Name: TABLE sf_kb_document_revision; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sf_kb_document_revision IS '知识文档不可变修订';


--
-- Name: COLUMN sf_kb_document_revision.revision_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document_revision.revision_id IS '修订ID';


--
-- Name: COLUMN sf_kb_document_revision.document_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document_revision.document_id IS '知识文档ID';


--
-- Name: COLUMN sf_kb_document_revision.revision_no; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document_revision.revision_no IS '系统修订序号';


--
-- Name: COLUMN sf_kb_document_revision.business_version; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document_revision.business_version IS '当时业务版本号';


--
-- Name: COLUMN sf_kb_document_revision.snapshot_json; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document_revision.snapshot_json IS '不含物理路径的完整逻辑快照JSON';


--
-- Name: COLUMN sf_kb_document_revision.diff_summary; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document_revision.diff_summary IS '系统差异摘要';


--
-- Name: COLUMN sf_kb_document_revision.change_note; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document_revision.change_note IS '用户修改说明';


--
-- Name: COLUMN sf_kb_document_revision.revised_by_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document_revision.revised_by_id IS '修订人ID';


--
-- Name: COLUMN sf_kb_document_revision.revised_by_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document_revision.revised_by_name IS '修订人名称快照';


--
-- Name: COLUMN sf_kb_document_revision.create_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document_revision.create_by IS '修订账号';


--
-- Name: COLUMN sf_kb_document_revision.create_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document_revision.create_user_id IS '创建人用户ID';


--
-- Name: COLUMN sf_kb_document_revision.create_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document_revision.create_time IS '修订时间';


--
-- Name: COLUMN sf_kb_document_revision.del_flag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document_revision.del_flag IS '删除标记：0未删除，删除后写入本行自增主键值';


--
-- Name: sf_kb_document_revision_revision_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.sf_kb_document_revision ALTER COLUMN revision_id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.sf_kb_document_revision_revision_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: sf_kb_document_tag; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sf_kb_document_tag (
    tag_id bigint NOT NULL,
    document_id bigint NOT NULL,
    tag_name character varying(30) NOT NULL COLLATE public.sfjz_ai_ci,
    del_flag character varying(20) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    create_by character varying(64) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    create_user_id bigint,
    create_time timestamp(0) without time zone DEFAULT (date_trunc('second'::text, statement_timestamp()))::timestamp without time zone NOT NULL,
    update_by character varying(64) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    update_user_id bigint,
    update_time timestamp(0) without time zone
);


--
-- Name: TABLE sf_kb_document_tag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sf_kb_document_tag IS '知识文档当前标签引用';


--
-- Name: COLUMN sf_kb_document_tag.tag_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document_tag.tag_id IS '标签引用ID';


--
-- Name: COLUMN sf_kb_document_tag.document_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document_tag.document_id IS '知识文档ID';


--
-- Name: COLUMN sf_kb_document_tag.tag_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document_tag.tag_name IS '标签名称';


--
-- Name: COLUMN sf_kb_document_tag.del_flag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document_tag.del_flag IS '删除标记：0未删除，删除后写入本行自增主键值';


--
-- Name: COLUMN sf_kb_document_tag.create_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document_tag.create_by IS '创建账号';


--
-- Name: COLUMN sf_kb_document_tag.create_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document_tag.create_user_id IS '创建人用户ID';


--
-- Name: COLUMN sf_kb_document_tag.create_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document_tag.create_time IS '创建时间';


--
-- Name: COLUMN sf_kb_document_tag.update_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document_tag.update_by IS '更新账号';


--
-- Name: COLUMN sf_kb_document_tag.update_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document_tag.update_user_id IS '更新人用户ID';


--
-- Name: COLUMN sf_kb_document_tag.update_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_document_tag.update_time IS '更新时间';


--
-- Name: sf_kb_document_tag_tag_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.sf_kb_document_tag ALTER COLUMN tag_id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.sf_kb_document_tag_tag_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: sf_kb_migration_state; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sf_kb_migration_state (
    migration_key character varying(100) NOT NULL COLLATE public.sfjz_ai_ci,
    dict_type_created smallint DEFAULT '0'::smallint NOT NULL,
    form_rule_created smallint DEFAULT '0'::smallint NOT NULL,
    create_time timestamp(0) without time zone DEFAULT (date_trunc('second'::text, statement_timestamp()))::timestamp without time zone NOT NULL,
    CONSTRAINT sf_kb_migration_state_dict_type_created_check CHECK (((dict_type_created >= 0) AND (dict_type_created <= 255))),
    CONSTRAINT sf_kb_migration_state_form_rule_created_check CHECK (((form_rule_created >= 0) AND (form_rule_created <= 255)))
);


--
-- Name: TABLE sf_kb_migration_state; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sf_kb_migration_state IS '知识库迁移安全状态';


--
-- Name: COLUMN sf_kb_migration_state.migration_key; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_migration_state.migration_key IS '迁移标识';


--
-- Name: COLUMN sf_kb_migration_state.dict_type_created; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_migration_state.dict_type_created IS '本迁移是否创建文档类型字典';


--
-- Name: COLUMN sf_kb_migration_state.form_rule_created; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_migration_state.form_rule_created IS '本迁移是否创建编号规则';


--
-- Name: sf_kb_search_daily; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sf_kb_search_daily (
    stat_date date NOT NULL,
    keyword character varying(100) NOT NULL COLLATE public.sfjz_ai_ci,
    search_count numeric(20,0) DEFAULT '1'::numeric NOT NULL,
    last_search_time timestamp(0) without time zone DEFAULT (date_trunc('second'::text, statement_timestamp()))::timestamp without time zone NOT NULL,
    CONSTRAINT sf_kb_search_daily_search_count_check CHECK (((search_count >= (0)::numeric) AND (search_count <= '18446744073709551615'::numeric)))
);


--
-- Name: TABLE sf_kb_search_daily; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sf_kb_search_daily IS '问题知识库每日搜索词统计';


--
-- Name: COLUMN sf_kb_search_daily.stat_date; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_search_daily.stat_date IS '搜索统计日期';


--
-- Name: COLUMN sf_kb_search_daily.keyword; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_search_daily.keyword IS '去除首尾空白后的搜索词';


--
-- Name: COLUMN sf_kb_search_daily.search_count; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_search_daily.search_count IS '当日有效搜索次数';


--
-- Name: COLUMN sf_kb_search_daily.last_search_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_kb_search_daily.last_search_time IS '最近搜索时间';


--
-- Name: sf_monthly_report; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sf_monthly_report (
    report_id bigint NOT NULL,
    report_year smallint NOT NULL,
    report_month smallint NOT NULL,
    received_month integer,
    received_ytd integer,
    bid_month integer,
    bid_ytd integer,
    new_projects integer,
    signed_ytd integer,
    pending_projects integer,
    summary_text text COLLATE public.sfjz_ai_ci,
    issue_text text COLLATE public.sfjz_ai_ci,
    next_plan_text text COLLATE public.sfjz_ai_ci,
    notes character varying(1000) COLLATE public.sfjz_ai_ci,
    attachment_json text COLLATE public.sfjz_ai_ci,
    snapshot_json text NOT NULL COLLATE public.sfjz_ai_ci,
    snapshot_time timestamp(0) without time zone NOT NULL,
    revision integer DEFAULT 0 NOT NULL,
    del_flag character varying(20) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    create_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    create_time timestamp(0) without time zone,
    update_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    update_time timestamp(0) without time zone
);


--
-- Name: TABLE sf_monthly_report; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sf_monthly_report IS '监造管理月报';


--
-- Name: COLUMN sf_monthly_report.report_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_monthly_report.report_id IS '月报ID';


--
-- Name: COLUMN sf_monthly_report.report_year; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_monthly_report.report_year IS '报告年份';


--
-- Name: COLUMN sf_monthly_report.report_month; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_monthly_report.report_month IS '报告月份（1-12）';


--
-- Name: COLUMN sf_monthly_report.received_month; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_monthly_report.received_month IS '本月收到合同信息数；NULL表示未填写';


--
-- Name: COLUMN sf_monthly_report.received_ytd; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_monthly_report.received_ytd IS '年累计收到合同信息数；NULL表示未填写';


--
-- Name: COLUMN sf_monthly_report.bid_month; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_monthly_report.bid_month IS '本月投标配合次数；NULL表示未填写';


--
-- Name: COLUMN sf_monthly_report.bid_ytd; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_monthly_report.bid_ytd IS '年累计投标配合次数；NULL表示未填写';


--
-- Name: COLUMN sf_monthly_report.new_projects; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_monthly_report.new_projects IS '本月新签项目数；NULL表示未填写';


--
-- Name: COLUMN sf_monthly_report.signed_ytd; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_monthly_report.signed_ytd IS '年累计已签监造协议数；NULL表示未填写';


--
-- Name: COLUMN sf_monthly_report.pending_projects; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_monthly_report.pending_projects IS '待签项目数（补充信息，不计入新签）；NULL表示未填写';


--
-- Name: COLUMN sf_monthly_report.summary_text; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_monthly_report.summary_text IS '本月工作概述（最多3000字）';


--
-- Name: COLUMN sf_monthly_report.issue_text; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_monthly_report.issue_text IS '问题与跟踪事项（最多3000字）';


--
-- Name: COLUMN sf_monthly_report.next_plan_text; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_monthly_report.next_plan_text IS '下月工作安排（最多3000字）';


--
-- Name: COLUMN sf_monthly_report.notes; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_monthly_report.notes IS '数据来源、修订原因或口径说明';


--
-- Name: COLUMN sf_monthly_report.attachment_json; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_monthly_report.attachment_json IS '来源附件元数据JSON数组';


--
-- Name: COLUMN sf_monthly_report.snapshot_json; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_monthly_report.snapshot_json IS '系统统计快照JSON（新建/刷新系统数据时生成）';


--
-- Name: COLUMN sf_monthly_report.snapshot_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_monthly_report.snapshot_time IS '系统统计快照生成时间';


--
-- Name: COLUMN sf_monthly_report.revision; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_monthly_report.revision IS '乐观并发版本号';


--
-- Name: COLUMN sf_monthly_report.del_flag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_monthly_report.del_flag IS '删除标记：0未删除，删除后写入本行自增主键值';


--
-- Name: COLUMN sf_monthly_report.create_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_monthly_report.create_by IS '创建者账号';


--
-- Name: COLUMN sf_monthly_report.create_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_monthly_report.create_time IS '创建时间';


--
-- Name: COLUMN sf_monthly_report.update_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_monthly_report.update_by IS '更新者账号';


--
-- Name: COLUMN sf_monthly_report.update_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_monthly_report.update_time IS '更新时间';


--
-- Name: sf_monthly_report_report_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.sf_monthly_report ALTER COLUMN report_id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.sf_monthly_report_report_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: sf_monthly_report_staff; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sf_monthly_report_staff (
    staff_id bigint NOT NULL,
    report_id bigint NOT NULL,
    unit_name character varying(80) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    resident_count integer,
    temporary_count integer,
    added_count integer,
    sort_order integer DEFAULT 0 NOT NULL,
    del_flag character varying(20) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    create_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    create_time timestamp(0) without time zone,
    update_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    update_time timestamp(0) without time zone
);


--
-- Name: TABLE sf_monthly_report_staff; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sf_monthly_report_staff IS '月报驻厂监造人员（分单位）';


--
-- Name: COLUMN sf_monthly_report_staff.staff_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_monthly_report_staff.staff_id IS '驻厂人员行ID';


--
-- Name: COLUMN sf_monthly_report_staff.report_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_monthly_report_staff.report_id IS '月报ID（sf_monthly_report.report_id）';


--
-- Name: COLUMN sf_monthly_report_staff.unit_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_monthly_report_staff.unit_name IS '监造单位名称';


--
-- Name: COLUMN sf_monthly_report_staff.resident_count; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_monthly_report_staff.resident_count IS '月末常驻人数；NULL表示未填写';


--
-- Name: COLUMN sf_monthly_report_staff.temporary_count; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_monthly_report_staff.temporary_count IS '月末临时人数；NULL表示未填写';


--
-- Name: COLUMN sf_monthly_report_staff.added_count; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_monthly_report_staff.added_count IS '本月新增人数（期间数，不与月末相加）；NULL表示未填写';


--
-- Name: COLUMN sf_monthly_report_staff.sort_order; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_monthly_report_staff.sort_order IS '排序号，越小越靠前';


--
-- Name: COLUMN sf_monthly_report_staff.del_flag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_monthly_report_staff.del_flag IS '删除标记：0未删除，删除后写入本行自增主键值';


--
-- Name: COLUMN sf_monthly_report_staff.create_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_monthly_report_staff.create_by IS '创建者账号';


--
-- Name: COLUMN sf_monthly_report_staff.create_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_monthly_report_staff.create_time IS '创建时间';


--
-- Name: COLUMN sf_monthly_report_staff.update_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_monthly_report_staff.update_by IS '更新者账号';


--
-- Name: COLUMN sf_monthly_report_staff.update_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_monthly_report_staff.update_time IS '更新时间';


--
-- Name: sf_monthly_report_staff_staff_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.sf_monthly_report_staff ALTER COLUMN staff_id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.sf_monthly_report_staff_staff_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: sf_nuclear_quality_plan; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sf_nuclear_quality_plan (
    plan_id bigint NOT NULL,
    template_type smallint DEFAULT '0'::smallint NOT NULL,
    project_name character varying(200) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    plan_title character varying(300) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    plan_no character varying(100) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    product_type character varying(100) COLLATE public.sfjz_ai_ci,
    subject character varying(255) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    revision character varying(50) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    status smallint DEFAULT '0'::smallint NOT NULL,
    stage integer DEFAULT 1 NOT NULL,
    workflow_instance_id bigint,
    current_node_name character varying(100) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    current_assignee_name character varying(500) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    form_json text COLLATE public.sfjz_ai_ci,
    attachment_json text COLLATE public.sfjz_ai_ci,
    del_flag character varying(20) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    create_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    create_user_id bigint,
    create_time timestamp(0) without time zone,
    update_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    update_user_id bigint,
    update_time timestamp(0) without time zone,
    remark character varying(500) COLLATE public.sfjz_ai_ci,
    version_root_id bigint,
    previous_plan_id bigint,
    next_plan_id bigint,
    CONSTRAINT sf_nuclear_quality_plan_status_check CHECK (((status >= 0) AND (status <= 255))),
    CONSTRAINT sf_nuclear_quality_plan_template_type_check CHECK (((template_type >= 0) AND (template_type <= 255)))
);


--
-- Name: TABLE sf_nuclear_quality_plan; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sf_nuclear_quality_plan IS '核电质量计划表';


--
-- Name: COLUMN sf_nuclear_quality_plan.plan_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_nuclear_quality_plan.plan_id IS '核电质量计划ID';


--
-- Name: COLUMN sf_nuclear_quality_plan.template_type; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_nuclear_quality_plan.template_type IS '模板类型（0广核 1中核）';


--
-- Name: COLUMN sf_nuclear_quality_plan.project_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_nuclear_quality_plan.project_name IS '项目名称';


--
-- Name: COLUMN sf_nuclear_quality_plan.plan_title; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_nuclear_quality_plan.plan_title IS '质量计划标题';


--
-- Name: COLUMN sf_nuclear_quality_plan.plan_no; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_nuclear_quality_plan.plan_no IS '质量计划编号';


--
-- Name: COLUMN sf_nuclear_quality_plan.product_type; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_nuclear_quality_plan.product_type IS '见证点模板产品类型；历史数据允许为空';


--
-- Name: COLUMN sf_nuclear_quality_plan.subject; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_nuclear_quality_plan.subject IS '制造工序/物料';


--
-- Name: COLUMN sf_nuclear_quality_plan.revision; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_nuclear_quality_plan.revision IS '版本';


--
-- Name: COLUMN sf_nuclear_quality_plan.status; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_nuclear_quality_plan.status IS '状态（0草稿 1编制中 2审批中 3已完成 4已关闭 5异常终止）';


--
-- Name: COLUMN sf_nuclear_quality_plan.stage; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_nuclear_quality_plan.stage IS '流程阶段';


--
-- Name: COLUMN sf_nuclear_quality_plan.workflow_instance_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_nuclear_quality_plan.workflow_instance_id IS '流程实例ID';


--
-- Name: COLUMN sf_nuclear_quality_plan.current_node_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_nuclear_quality_plan.current_node_name IS '当前节点';


--
-- Name: COLUMN sf_nuclear_quality_plan.current_assignee_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_nuclear_quality_plan.current_assignee_name IS '当前办理人';


--
-- Name: COLUMN sf_nuclear_quality_plan.form_json; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_nuclear_quality_plan.form_json IS '质量计划表单JSON';


--
-- Name: COLUMN sf_nuclear_quality_plan.attachment_json; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_nuclear_quality_plan.attachment_json IS '附件JSON';


--
-- Name: COLUMN sf_nuclear_quality_plan.del_flag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_nuclear_quality_plan.del_flag IS '删除标记：0未删除，删除后写入本行自增主键值';


--
-- Name: COLUMN sf_nuclear_quality_plan.create_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_nuclear_quality_plan.create_by IS '创建者';


--
-- Name: COLUMN sf_nuclear_quality_plan.create_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_nuclear_quality_plan.create_user_id IS '创建人用户ID';


--
-- Name: COLUMN sf_nuclear_quality_plan.create_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_nuclear_quality_plan.create_time IS '创建时间';


--
-- Name: COLUMN sf_nuclear_quality_plan.update_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_nuclear_quality_plan.update_by IS '更新者';


--
-- Name: COLUMN sf_nuclear_quality_plan.update_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_nuclear_quality_plan.update_user_id IS '更新人用户ID';


--
-- Name: COLUMN sf_nuclear_quality_plan.update_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_nuclear_quality_plan.update_time IS '更新时间';


--
-- Name: COLUMN sf_nuclear_quality_plan.remark; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_nuclear_quality_plan.remark IS '备注';


--
-- Name: COLUMN sf_nuclear_quality_plan.version_root_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_nuclear_quality_plan.version_root_id IS '版本系列根ID';


--
-- Name: COLUMN sf_nuclear_quality_plan.previous_plan_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_nuclear_quality_plan.previous_plan_id IS '前序版本ID';


--
-- Name: COLUMN sf_nuclear_quality_plan.next_plan_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_nuclear_quality_plan.next_plan_id IS '后继版本ID';


--
-- Name: sf_nuclear_quality_plan_edit_record; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sf_nuclear_quality_plan_edit_record (
    record_id bigint NOT NULL,
    plan_id bigint NOT NULL,
    workflow_instance_id bigint CONSTRAINT sf_nuclear_quality_plan_edit_reco_workflow_instance_id_not_null NOT NULL,
    node_code character varying(100) NOT NULL COLLATE public.sfjz_ai_ci,
    node_name character varying(200) NOT NULL COLLATE public.sfjz_ai_ci,
    operator_user_id bigint NOT NULL,
    operator_user_name character varying(200) NOT NULL COLLATE public.sfjz_ai_ci,
    before_snapshot_json text CONSTRAINT sf_nuclear_quality_plan_edit_reco_before_snapshot_json_not_null NOT NULL COLLATE public.sfjz_ai_ci,
    after_snapshot_json text CONSTRAINT sf_nuclear_quality_plan_edit_recor_after_snapshot_json_not_null NOT NULL COLLATE public.sfjz_ai_ci,
    create_time timestamp(0) without time zone DEFAULT (date_trunc('second'::text, statement_timestamp()))::timestamp without time zone NOT NULL,
    del_flag character varying(20) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci
);


--
-- Name: TABLE sf_nuclear_quality_plan_edit_record; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sf_nuclear_quality_plan_edit_record IS '核电质量计划正文及附件修改记录';


--
-- Name: COLUMN sf_nuclear_quality_plan_edit_record.record_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_nuclear_quality_plan_edit_record.record_id IS '修改记录主键';


--
-- Name: COLUMN sf_nuclear_quality_plan_edit_record.plan_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_nuclear_quality_plan_edit_record.plan_id IS '质量计划ID';


--
-- Name: COLUMN sf_nuclear_quality_plan_edit_record.workflow_instance_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_nuclear_quality_plan_edit_record.workflow_instance_id IS '本次修改所在流程实例ID';


--
-- Name: COLUMN sf_nuclear_quality_plan_edit_record.node_code; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_nuclear_quality_plan_edit_record.node_code IS '实例节点编码快照';


--
-- Name: COLUMN sf_nuclear_quality_plan_edit_record.node_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_nuclear_quality_plan_edit_record.node_name IS '实例节点名称快照';


--
-- Name: COLUMN sf_nuclear_quality_plan_edit_record.operator_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_nuclear_quality_plan_edit_record.operator_user_id IS '修改人用户ID';


--
-- Name: COLUMN sf_nuclear_quality_plan_edit_record.operator_user_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_nuclear_quality_plan_edit_record.operator_user_name IS '修改人名称快照';


--
-- Name: COLUMN sf_nuclear_quality_plan_edit_record.before_snapshot_json; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_nuclear_quality_plan_edit_record.before_snapshot_json IS '修改前正文和附件JSON';


--
-- Name: COLUMN sf_nuclear_quality_plan_edit_record.after_snapshot_json; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_nuclear_quality_plan_edit_record.after_snapshot_json IS '修改后正文和附件JSON';


--
-- Name: COLUMN sf_nuclear_quality_plan_edit_record.create_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_nuclear_quality_plan_edit_record.create_time IS '修改时间';


--
-- Name: COLUMN sf_nuclear_quality_plan_edit_record.del_flag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_nuclear_quality_plan_edit_record.del_flag IS '删除标记：0未删除，删除后写入本行自增主键值';


--
-- Name: sf_nuclear_quality_plan_edit_record_record_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.sf_nuclear_quality_plan_edit_record ALTER COLUMN record_id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.sf_nuclear_quality_plan_edit_record_record_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: sf_nuclear_quality_plan_plan_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.sf_nuclear_quality_plan ALTER COLUMN plan_id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.sf_nuclear_quality_plan_plan_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: sf_quality_monitor_release; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sf_quality_monitor_release (
    release_id bigint NOT NULL,
    release_no character varying(64) NOT NULL COLLATE public.sfjz_ai_ci,
    project_name character varying(200) NOT NULL COLLATE public.sfjz_ai_ci,
    contract_no character varying(120) NOT NULL COLLATE public.sfjz_ai_ci,
    purchase_package_no character varying(120) NOT NULL COLLATE public.sfjz_ai_ci,
    box_no character varying(120) NOT NULL COLLATE public.sfjz_ai_ci,
    supplier character varying(200) NOT NULL COLLATE public.sfjz_ai_ci,
    manufacturer character varying(200) NOT NULL COLLATE public.sfjz_ai_ci,
    initiator character varying(100) NOT NULL COLLATE public.sfjz_ai_ci,
    release_conclusion character varying(50) COLLATE public.sfjz_ai_ci,
    enable_monitor smallint DEFAULT '0'::smallint NOT NULL,
    monitor_status smallint DEFAULT '0'::smallint NOT NULL,
    status smallint DEFAULT '0'::smallint NOT NULL,
    stage smallint DEFAULT '1'::smallint NOT NULL,
    workflow_instance_id bigint,
    form_json jsonb,
    attachment_json jsonb,
    del_flag character varying(20) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    create_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    create_user_id bigint,
    create_time timestamp(0) without time zone,
    update_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    update_user_id bigint,
    update_time timestamp(0) without time zone,
    remark character varying(500) COLLATE public.sfjz_ai_ci,
    supervision_agreement_id bigint
);


--
-- Name: TABLE sf_quality_monitor_release; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sf_quality_monitor_release IS '质量监装放行单';


--
-- Name: COLUMN sf_quality_monitor_release.release_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_quality_monitor_release.release_id IS '质量监装放行ID';


--
-- Name: COLUMN sf_quality_monitor_release.release_no; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_quality_monitor_release.release_no IS '单据编号';


--
-- Name: COLUMN sf_quality_monitor_release.project_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_quality_monitor_release.project_name IS '项目名称';


--
-- Name: COLUMN sf_quality_monitor_release.contract_no; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_quality_monitor_release.contract_no IS '合同号';


--
-- Name: COLUMN sf_quality_monitor_release.purchase_package_no; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_quality_monitor_release.purchase_package_no IS '采购包号';


--
-- Name: COLUMN sf_quality_monitor_release.box_no; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_quality_monitor_release.box_no IS '箱号';


--
-- Name: COLUMN sf_quality_monitor_release.supplier; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_quality_monitor_release.supplier IS '供应商';


--
-- Name: COLUMN sf_quality_monitor_release.manufacturer; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_quality_monitor_release.manufacturer IS '制造商';


--
-- Name: COLUMN sf_quality_monitor_release.initiator; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_quality_monitor_release.initiator IS '发起人';


--
-- Name: COLUMN sf_quality_monitor_release.release_conclusion; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_quality_monitor_release.release_conclusion IS '放行结论';


--
-- Name: COLUMN sf_quality_monitor_release.enable_monitor; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_quality_monitor_release.enable_monitor IS '是否开启监装放行：0否 1是';


--
-- Name: COLUMN sf_quality_monitor_release.monitor_status; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_quality_monitor_release.monitor_status IS '监装状态：0未开启 1办理中 2已关闭';


--
-- Name: COLUMN sf_quality_monitor_release.status; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_quality_monitor_release.status IS '业务状态：0草稿 1审批中 2质量放行已关闭 3监装中 4已归档 5异常终止';


--
-- Name: COLUMN sf_quality_monitor_release.stage; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_quality_monitor_release.stage IS '业务阶段：1物流发起 2放行准备 3质量放行 4审批关闭 5监装准备 6监装执行 7监装审批关闭 8完成';


--
-- Name: COLUMN sf_quality_monitor_release.workflow_instance_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_quality_monitor_release.workflow_instance_id IS '通用流程实例ID';


--
-- Name: COLUMN sf_quality_monitor_release.form_json; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_quality_monitor_release.form_json IS '节点表单JSON';


--
-- Name: COLUMN sf_quality_monitor_release.attachment_json; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_quality_monitor_release.attachment_json IS '物流发起放行附件JSON';


--
-- Name: COLUMN sf_quality_monitor_release.del_flag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_quality_monitor_release.del_flag IS '删除标记：0未删除，删除后写入本行自增主键值';


--
-- Name: COLUMN sf_quality_monitor_release.create_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_quality_monitor_release.create_by IS '创建者';


--
-- Name: COLUMN sf_quality_monitor_release.create_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_quality_monitor_release.create_user_id IS '创建人用户ID';


--
-- Name: COLUMN sf_quality_monitor_release.create_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_quality_monitor_release.create_time IS '创建时间';


--
-- Name: COLUMN sf_quality_monitor_release.update_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_quality_monitor_release.update_by IS '更新者';


--
-- Name: COLUMN sf_quality_monitor_release.update_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_quality_monitor_release.update_user_id IS '更新人用户ID';


--
-- Name: COLUMN sf_quality_monitor_release.update_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_quality_monitor_release.update_time IS '更新时间';


--
-- Name: COLUMN sf_quality_monitor_release.remark; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_quality_monitor_release.remark IS '备注';


--
-- Name: COLUMN sf_quality_monitor_release.supervision_agreement_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_quality_monitor_release.supervision_agreement_id IS '发起时关联的监造协议台账ID，历史实例不回填';


--
-- Name: sf_quality_monitor_release_release_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.sf_quality_monitor_release ALTER COLUMN release_id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.sf_quality_monitor_release_release_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: sf_rca_report; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sf_rca_report (
    report_id bigint NOT NULL,
    report_no character varying(64) NOT NULL COLLATE public.sfjz_ai_ci,
    source_plan_id bigint,
    project_name character varying(200) COLLATE public.sfjz_ai_ci,
    job_no character varying(100) COLLATE public.sfjz_ai_ci,
    component_name character varying(200) COLLATE public.sfjz_ai_ci,
    product_type character varying(100) COLLATE public.sfjz_ai_ci,
    issue_category smallint,
    issue_level smallint,
    work_contact_id bigint,
    work_contact_no character varying(64) COLLATE public.sfjz_ai_ci,
    compiler_user_id bigint NOT NULL,
    compiler_user_name character varying(100) NOT NULL COLLATE public.sfjz_ai_ci,
    compile_date date NOT NULL,
    problem_description character varying(2000) COLLATE public.sfjz_ai_ci,
    process_dict_id bigint,
    process_name character varying(100) COLLATE public.sfjz_ai_ci,
    witness_point_dict_id bigint,
    witness_point_name character varying(100) COLLATE public.sfjz_ai_ci,
    status smallint DEFAULT '0'::smallint NOT NULL,
    stage smallint DEFAULT '0'::smallint NOT NULL,
    workflow_instance_id bigint,
    form_json jsonb,
    attachment_json jsonb,
    del_flag character varying(20) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    create_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    create_user_id bigint,
    create_time timestamp(0) without time zone,
    update_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    update_user_id bigint,
    update_time timestamp(0) without time zone,
    remark character varying(500) COLLATE public.sfjz_ai_ci
);


--
-- Name: TABLE sf_rca_report; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sf_rca_report IS 'RCA报告';


--
-- Name: COLUMN sf_rca_report.report_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_rca_report.report_id IS 'RCA报告ID';


--
-- Name: COLUMN sf_rca_report.report_no; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_rca_report.report_no IS '报告编号';


--
-- Name: COLUMN sf_rca_report.source_plan_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_rca_report.source_plan_id IS '来源厂内见证计划ID';


--
-- Name: COLUMN sf_rca_report.project_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_rca_report.project_name IS '项目名称';


--
-- Name: COLUMN sf_rca_report.job_no; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_rca_report.job_no IS '制造工号';


--
-- Name: COLUMN sf_rca_report.component_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_rca_report.component_name IS '部组件名称';


--
-- Name: COLUMN sf_rca_report.product_type; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_rca_report.product_type IS '产品类型';


--
-- Name: COLUMN sf_rca_report.issue_category; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_rca_report.issue_category IS '问题归类：0质量 1技术 2管理 3其他';


--
-- Name: COLUMN sf_rca_report.issue_level; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_rca_report.issue_level IS '问题等级：0一般 1重要';


--
-- Name: COLUMN sf_rca_report.work_contact_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_rca_report.work_contact_id IS '工作联系单ID';


--
-- Name: COLUMN sf_rca_report.work_contact_no; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_rca_report.work_contact_no IS '工作联系单编号快照';


--
-- Name: COLUMN sf_rca_report.compiler_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_rca_report.compiler_user_id IS '编制人用户ID';


--
-- Name: COLUMN sf_rca_report.compiler_user_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_rca_report.compiler_user_name IS '编制人名称快照';


--
-- Name: COLUMN sf_rca_report.compile_date; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_rca_report.compile_date IS '编制日期';


--
-- Name: COLUMN sf_rca_report.problem_description; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_rca_report.problem_description IS '问题描述';


--
-- Name: COLUMN sf_rca_report.process_dict_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_rca_report.process_dict_id IS '工序字典项ID';


--
-- Name: COLUMN sf_rca_report.process_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_rca_report.process_name IS '工序名称快照';


--
-- Name: COLUMN sf_rca_report.witness_point_dict_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_rca_report.witness_point_dict_id IS '见证点字典项ID';


--
-- Name: COLUMN sf_rca_report.witness_point_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_rca_report.witness_point_name IS '见证点名称快照';


--
-- Name: COLUMN sf_rca_report.status; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_rca_report.status IS '业务状态：0草稿 1处理中 2已关闭 3异常终止';


--
-- Name: COLUMN sf_rca_report.stage; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_rca_report.stage IS '阶段：0问题登记 1组织原因分析 2责任判定与纠正措施 3关闭验证 4完成';


--
-- Name: COLUMN sf_rca_report.workflow_instance_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_rca_report.workflow_instance_id IS '通用流程实例ID';


--
-- Name: COLUMN sf_rca_report.form_json; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_rca_report.form_json IS '分阶段表单JSON';


--
-- Name: COLUMN sf_rca_report.attachment_json; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_rca_report.attachment_json IS '附件JSON';


--
-- Name: COLUMN sf_rca_report.del_flag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_rca_report.del_flag IS '删除标记：0未删除，删除后写入本行自增主键值';


--
-- Name: COLUMN sf_rca_report.create_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_rca_report.create_by IS '创建者';


--
-- Name: COLUMN sf_rca_report.create_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_rca_report.create_user_id IS '创建人用户ID';


--
-- Name: COLUMN sf_rca_report.create_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_rca_report.create_time IS '创建时间';


--
-- Name: COLUMN sf_rca_report.update_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_rca_report.update_by IS '更新者';


--
-- Name: COLUMN sf_rca_report.update_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_rca_report.update_user_id IS '更新人用户ID';


--
-- Name: COLUMN sf_rca_report.update_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_rca_report.update_time IS '更新时间';


--
-- Name: COLUMN sf_rca_report.remark; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_rca_report.remark IS '备注';


--
-- Name: sf_rca_report_report_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.sf_rca_report ALTER COLUMN report_id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.sf_rca_report_report_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: sf_supervision_agreement; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sf_supervision_agreement (
    agreement_id bigint NOT NULL,
    factory_job_no_capacity character varying(100) NOT NULL COLLATE public.sfjz_ai_ci,
    schedule_p1 date,
    product_type character varying(100) COLLATE public.sfjz_ai_ci,
    is_nuclear smallint DEFAULT '0'::smallint NOT NULL,
    project_name character varying(200) NOT NULL COLLATE public.sfjz_ai_ci,
    agreement_status smallint,
    supervisor_party character varying(100) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    supervisors character varying(500) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    decompose_status character varying(1) DEFAULT '0'::character varying COLLATE public.sfjz_ai_ci,
    owner_names character varying(500) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    has_ab_witness character varying(1) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    internal_witness_count integer,
    supplier_witness_count integer,
    focus_content character varying(1000) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    attachment_json text COLLATE public.sfjz_ai_ci,
    source_file_name character varying(255) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    remind_status character varying(1) DEFAULT '0'::character varying COLLATE public.sfjz_ai_ci,
    del_flag character varying(20) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    remark character varying(500) COLLATE public.sfjz_ai_ci,
    create_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    create_user_id bigint,
    create_time timestamp(0) without time zone,
    update_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    update_user_id bigint,
    update_time timestamp(0) without time zone,
    contract_no character varying(120),
    purchase_package_no character varying(120),
    supervisor_contact character varying(100) DEFAULT NULL::character varying,
    maintenance_status smallint DEFAULT 1 NOT NULL,
    CONSTRAINT sf_supervision_agreement_agreement_status_check CHECK (((agreement_status >= 0) AND (agreement_status <= 255))),
    CONSTRAINT sf_supervision_agreement_is_nuclear_check CHECK (((is_nuclear >= 0) AND (is_nuclear <= 255))),
    CONSTRAINT sf_supervision_agreement_maintenance_status_check CHECK ((maintenance_status = ANY (ARRAY[0, 1])))
);


--
-- Name: TABLE sf_supervision_agreement; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sf_supervision_agreement IS '监造协议台账';


--
-- Name: COLUMN sf_supervision_agreement.agreement_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supervision_agreement.agreement_id IS '监造协议台账ID';


--
-- Name: COLUMN sf_supervision_agreement.factory_job_no_capacity; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supervision_agreement.factory_job_no_capacity IS '厂内工号及容量';


--
-- Name: COLUMN sf_supervision_agreement.schedule_p1; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supervision_agreement.schedule_p1 IS '排产情况（P1）';


--
-- Name: COLUMN sf_supervision_agreement.product_type; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supervision_agreement.product_type IS '见证点模板产品类型；历史数据允许为空';


--
-- Name: COLUMN sf_supervision_agreement.is_nuclear; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supervision_agreement.is_nuclear IS '是否核电（0否 1是）';


--
-- Name: COLUMN sf_supervision_agreement.project_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supervision_agreement.project_name IS '项目名称';


--
-- Name: COLUMN sf_supervision_agreement.agreement_status; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supervision_agreement.agreement_status IS '签订情况（0监造协议已签订 1监造协议待签订 2监造协议洽谈中 3无监造 4核电MQCP 5项目MPP由服务事业部负责 6预投工号事业部负责）';


--
-- Name: COLUMN sf_supervision_agreement.supervisor_party; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supervision_agreement.supervisor_party IS '监理方编码（0CNPEC监理 1电能北京 2西安热工院 3国家能源 4中核监理 5中煤工程咨询监理 6北京中唐电监理 7北京华电万方 8北京华电监理）';


--
-- Name: COLUMN sf_supervision_agreement.supervisors; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supervision_agreement.supervisors IS '监理人员userId列表，多userId用/分隔；后端翻译为姓名展示';


--
-- Name: COLUMN sf_supervision_agreement.decompose_status; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supervision_agreement.decompose_status IS '见证计划分解情况：0未分解 1部分分解 2已分解';


--
-- Name: COLUMN sf_supervision_agreement.owner_names; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supervision_agreement.owner_names IS '负责人userId列表，多userId用/分隔；后端翻译为姓名展示';


--
-- Name: COLUMN sf_supervision_agreement.has_ab_witness; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supervision_agreement.has_ab_witness IS '是否含A、B类见证点：Y是 N否';


--
-- Name: COLUMN sf_supervision_agreement.internal_witness_count; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supervision_agreement.internal_witness_count IS '厂内见证点数（不含R点）';


--
-- Name: COLUMN sf_supervision_agreement.supplier_witness_count; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supervision_agreement.supplier_witness_count IS '供方见证点数';


--
-- Name: COLUMN sf_supervision_agreement.focus_content; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supervision_agreement.focus_content IS '需重点关注内容';


--
-- Name: COLUMN sf_supervision_agreement.attachment_json; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supervision_agreement.attachment_json IS '协议附件或来源文件元数据JSON';


--
-- Name: COLUMN sf_supervision_agreement.source_file_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supervision_agreement.source_file_name IS '来源文件名称';


--
-- Name: COLUMN sf_supervision_agreement.remind_status; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supervision_agreement.remind_status IS '提醒状态：0未提醒 1已提醒 2已处理';


--
-- Name: COLUMN sf_supervision_agreement.del_flag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supervision_agreement.del_flag IS '删除标记：0未删除，删除后写入本行自增主键值';


--
-- Name: COLUMN sf_supervision_agreement.remark; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supervision_agreement.remark IS '备注';


--
-- Name: COLUMN sf_supervision_agreement.create_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supervision_agreement.create_by IS '创建者';


--
-- Name: COLUMN sf_supervision_agreement.create_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supervision_agreement.create_user_id IS '创建人用户ID';


--
-- Name: COLUMN sf_supervision_agreement.create_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supervision_agreement.create_time IS '创建时间';


--
-- Name: COLUMN sf_supervision_agreement.update_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supervision_agreement.update_by IS '更新者';


--
-- Name: COLUMN sf_supervision_agreement.update_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supervision_agreement.update_user_id IS '更新人用户ID';


--
-- Name: COLUMN sf_supervision_agreement.update_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supervision_agreement.update_time IS '更新时间';


--
-- Name: COLUMN sf_supervision_agreement.contract_no; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supervision_agreement.contract_no IS '合同号';


--
-- Name: COLUMN sf_supervision_agreement.purchase_package_no; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supervision_agreement.purchase_package_no IS '采购包号';


--
-- Name: COLUMN sf_supervision_agreement.supervisor_contact; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supervision_agreement.supervisor_contact IS '监理联系方式';


--
-- Name: COLUMN sf_supervision_agreement.maintenance_status; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supervision_agreement.maintenance_status IS '维护状态：0待完善草稿，1已完善';


--
-- Name: sf_supervision_agreement_agreement_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.sf_supervision_agreement ALTER COLUMN agreement_id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.sf_supervision_agreement_agreement_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: sf_supplier_witness_plan; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sf_supplier_witness_plan (
    plan_id bigint NOT NULL,
    active_key character varying(64) COLLATE public.sfjz_ai_ci,
    job_no character varying(100) NOT NULL COLLATE public.sfjz_ai_ci,
    project_name character varying(200) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    plan_basis smallint,
    component_name character varying(100) NOT NULL COLLATE public.sfjz_ai_ci,
    plan_process character varying(100) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    witness_point character varying(100) NOT NULL COLLATE public.sfjz_ai_ci,
    planned_witness_date date,
    notice_work_days bigint DEFAULT '0'::bigint NOT NULL,
    notice_date date,
    owner_name character varying(64) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    witness_result smallint DEFAULT '0'::smallint NOT NULL,
    supplier_name character varying(200) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    supplier_contact character varying(64) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    supplier_phone character varying(50) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    supervision_unit character varying(200) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    supervision_representative character varying(64) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    supervision_phone character varying(50) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    purchase_owner_name character varying(64) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    product_storage_date date,
    mqcp_flag smallint DEFAULT '0'::smallint NOT NULL,
    is_nuclear smallint DEFAULT '0'::smallint NOT NULL,
    plan_status smallint DEFAULT '2'::smallint NOT NULL,
    current_notice_id bigint,
    current_notice_no character varying(100) COLLATE public.sfjz_ai_ci,
    notice_version bigint DEFAULT '0'::bigint NOT NULL,
    actual_witness_date date,
    exception_note character varying(500) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    version bigint DEFAULT '0'::bigint NOT NULL,
    del_flag character varying(20) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    create_by character varying(64) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    create_user_id bigint,
    create_time timestamp(0) without time zone DEFAULT (date_trunc('second'::text, statement_timestamp()))::timestamp without time zone NOT NULL,
    update_by character varying(64) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    update_user_id bigint,
    update_time timestamp(0) without time zone DEFAULT (date_trunc('second'::text, statement_timestamp()))::timestamp without time zone NOT NULL,
    remark character varying(500) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    CONSTRAINT sf_supplier_witness_plan_is_nuclear_check CHECK (((is_nuclear >= 0) AND (is_nuclear <= 255))),
    CONSTRAINT sf_supplier_witness_plan_mqcp_flag_check CHECK (((mqcp_flag >= 0) AND (mqcp_flag <= 255))),
    CONSTRAINT sf_supplier_witness_plan_notice_version_check CHECK (((notice_version >= 0) AND (notice_version <= '4294967295'::bigint))),
    CONSTRAINT sf_supplier_witness_plan_notice_work_days_check CHECK (((notice_work_days >= 0) AND (notice_work_days <= '4294967295'::bigint))),
    CONSTRAINT sf_supplier_witness_plan_plan_basis_check CHECK (((plan_basis >= 0) AND (plan_basis <= 255))),
    CONSTRAINT sf_supplier_witness_plan_plan_status_check CHECK (((plan_status >= 0) AND (plan_status <= 255))),
    CONSTRAINT sf_supplier_witness_plan_version_check CHECK (((version >= 0) AND (version <= '4294967295'::bigint))),
    CONSTRAINT sf_supplier_witness_plan_witness_result_check CHECK (((witness_result >= 0) AND (witness_result <= 255)))
);


--
-- Name: TABLE sf_supplier_witness_plan; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sf_supplier_witness_plan IS '供方见证计划';


--
-- Name: COLUMN sf_supplier_witness_plan.plan_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supplier_witness_plan.plan_id IS '供方见证计划ID';


--
-- Name: COLUMN sf_supplier_witness_plan.active_key; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supplier_witness_plan.active_key IS '未删除记录业务唯一键';


--
-- Name: COLUMN sf_supplier_witness_plan.job_no; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supplier_witness_plan.job_no IS '工号';


--
-- Name: COLUMN sf_supplier_witness_plan.project_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supplier_witness_plan.project_name IS '项目';


--
-- Name: COLUMN sf_supplier_witness_plan.plan_basis; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supplier_witness_plan.plan_basis IS '计划依据类型（编码由后端元数据提供）';


--
-- Name: COLUMN sf_supplier_witness_plan.component_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supplier_witness_plan.component_name IS '部件名称';


--
-- Name: COLUMN sf_supplier_witness_plan.plan_process; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supplier_witness_plan.plan_process IS '工序，可空';


--
-- Name: COLUMN sf_supplier_witness_plan.witness_point; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supplier_witness_plan.witness_point IS '见证点';


--
-- Name: COLUMN sf_supplier_witness_plan.planned_witness_date; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supplier_witness_plan.planned_witness_date IS '计划见证日期';


--
-- Name: COLUMN sf_supplier_witness_plan.notice_work_days; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supplier_witness_plan.notice_work_days IS '提前通知天数';


--
-- Name: COLUMN sf_supplier_witness_plan.notice_date; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supplier_witness_plan.notice_date IS '手工提前通知日期';


--
-- Name: COLUMN sf_supplier_witness_plan.owner_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supplier_witness_plan.owner_name IS '负责人姓名快照';


--
-- Name: COLUMN sf_supplier_witness_plan.witness_result; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supplier_witness_plan.witness_result IS '见证结果（编码由后端元数据提供）';


--
-- Name: COLUMN sf_supplier_witness_plan.supplier_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supplier_witness_plan.supplier_name IS '供方';


--
-- Name: COLUMN sf_supplier_witness_plan.supplier_contact; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supplier_witness_plan.supplier_contact IS '供方联系人';


--
-- Name: COLUMN sf_supplier_witness_plan.supplier_phone; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supplier_witness_plan.supplier_phone IS '供方联系电话';


--
-- Name: COLUMN sf_supplier_witness_plan.supervision_unit; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supplier_witness_plan.supervision_unit IS '监理单位';


--
-- Name: COLUMN sf_supplier_witness_plan.supervision_representative; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supplier_witness_plan.supervision_representative IS '监理方代表';


--
-- Name: COLUMN sf_supplier_witness_plan.supervision_phone; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supplier_witness_plan.supervision_phone IS '监理联系电话';


--
-- Name: COLUMN sf_supplier_witness_plan.purchase_owner_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supplier_witness_plan.purchase_owner_name IS '采购条线负责人';


--
-- Name: COLUMN sf_supplier_witness_plan.product_storage_date; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supplier_witness_plan.product_storage_date IS '产品入库期';


--
-- Name: COLUMN sf_supplier_witness_plan.mqcp_flag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supplier_witness_plan.mqcp_flag IS '是否已上MQCP平台（0否 1是）';


--
-- Name: COLUMN sf_supplier_witness_plan.is_nuclear; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supplier_witness_plan.is_nuclear IS '是否核电（0否 1是），由监造协议台账判定';


--
-- Name: COLUMN sf_supplier_witness_plan.plan_status; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supplier_witness_plan.plan_status IS '计划状态（0待下达 1已下达待确认 2待发通知单 3待执行 4执行中 5执行完毕）';


--
-- Name: COLUMN sf_supplier_witness_plan.current_notice_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supplier_witness_plan.current_notice_id IS '当前有效见证通知ID';


--
-- Name: COLUMN sf_supplier_witness_plan.current_notice_no; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supplier_witness_plan.current_notice_no IS '当前有效见证通知编号';


--
-- Name: COLUMN sf_supplier_witness_plan.notice_version; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supplier_witness_plan.notice_version IS '累计通知版本';


--
-- Name: COLUMN sf_supplier_witness_plan.actual_witness_date; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supplier_witness_plan.actual_witness_date IS '实际见证日期';


--
-- Name: COLUMN sf_supplier_witness_plan.exception_note; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supplier_witness_plan.exception_note IS '异常说明';


--
-- Name: COLUMN sf_supplier_witness_plan.version; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supplier_witness_plan.version IS '计划内容乐观锁版本';


--
-- Name: COLUMN sf_supplier_witness_plan.del_flag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supplier_witness_plan.del_flag IS '删除标记：0未删除，删除后写入本行计划ID';


--
-- Name: COLUMN sf_supplier_witness_plan.create_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supplier_witness_plan.create_user_id IS '创建人用户ID';


--
-- Name: COLUMN sf_supplier_witness_plan.update_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supplier_witness_plan.update_user_id IS '更新人用户ID';


--
-- Name: sf_supplier_witness_plan_log; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sf_supplier_witness_plan_log (
    log_id bigint NOT NULL,
    plan_id bigint NOT NULL,
    action_type smallint NOT NULL,
    before_status smallint,
    after_status smallint,
    plan_version bigint NOT NULL,
    opinion character varying(500) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    notice_id bigint,
    notice_version bigint,
    operator_user_id bigint,
    operator_name character varying(64) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    create_time timestamp(0) without time zone DEFAULT (date_trunc('second'::text, statement_timestamp()))::timestamp without time zone NOT NULL,
    CONSTRAINT sf_supplier_witness_plan_log_action_type_check CHECK (((action_type >= 0) AND (action_type <= 255))),
    CONSTRAINT sf_supplier_witness_plan_log_after_status_check CHECK (((after_status >= 0) AND (after_status <= 255))),
    CONSTRAINT sf_supplier_witness_plan_log_before_status_check CHECK (((before_status >= 0) AND (before_status <= 255))),
    CONSTRAINT sf_supplier_witness_plan_log_notice_version_check CHECK (((notice_version >= 0) AND (notice_version <= '4294967295'::bigint))),
    CONSTRAINT sf_supplier_witness_plan_log_plan_version_check CHECK (((plan_version >= 0) AND (plan_version <= '4294967295'::bigint)))
);


--
-- Name: TABLE sf_supplier_witness_plan_log; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sf_supplier_witness_plan_log IS '供方见证计划不可变操作日志';


--
-- Name: COLUMN sf_supplier_witness_plan_log.action_type; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supplier_witness_plan_log.action_type IS '动作（0新建 1修改 2下达 3确认 4退回 5下发通知单 6通知单提交 7见证完成 8通知单失效 9删除 10导入新增 11导入更新 12复制新增）';


--
-- Name: COLUMN sf_supplier_witness_plan_log.before_status; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supplier_witness_plan_log.before_status IS '操作前计划状态';


--
-- Name: COLUMN sf_supplier_witness_plan_log.after_status; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supplier_witness_plan_log.after_status IS '操作后计划状态';


--
-- Name: COLUMN sf_supplier_witness_plan_log.plan_version; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supplier_witness_plan_log.plan_version IS '操作时计划内容版本';


--
-- Name: COLUMN sf_supplier_witness_plan_log.notice_version; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_supplier_witness_plan_log.notice_version IS '关联通知版本';


--
-- Name: sf_supplier_witness_plan_log_log_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.sf_supplier_witness_plan_log ALTER COLUMN log_id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.sf_supplier_witness_plan_log_log_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: sf_supplier_witness_plan_plan_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.sf_supplier_witness_plan ALTER COLUMN plan_id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.sf_supplier_witness_plan_plan_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: sf_witness_notice; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sf_witness_notice (
    notice_id bigint NOT NULL,
    internal_plan_id bigint,
    supplier_plan_id bigint,
    supplier_plan_version bigint,
    workflow_instance_id bigint,
    active_key character varying(128) COLLATE public.sfjz_ai_ci,
    notice_no character varying(64) NOT NULL COLLATE public.sfjz_ai_ci,
    category_type smallint DEFAULT '0'::smallint,
    product_type smallint DEFAULT '0'::smallint,
    source_product_type character varying(100) COLLATE public.sfjz_ai_ci,
    job_no character varying(100) COLLATE public.sfjz_ai_ci,
    project_name character varying(100) COLLATE public.sfjz_ai_ci,
    plan_basis smallint,
    component_name character varying(100) COLLATE public.sfjz_ai_ci,
    supplier_name character varying(100) COLLATE public.sfjz_ai_ci,
    plan_process character varying(100) COLLATE public.sfjz_ai_ci,
    witness_point character varying(100) COLLATE public.sfjz_ai_ci,
    planned_witness_date date,
    witness_date date,
    notice_work_days integer,
    notice_date date,
    work_area character varying(100) COLLATE public.sfjz_ai_ci,
    serial_no character varying(64) COLLATE public.sfjz_ai_ci,
    is_ab smallint,
    match_offset integer,
    customer_witness smallint DEFAULT '1'::smallint NOT NULL,
    is_nuclear smallint DEFAULT '0'::smallint NOT NULL,
    supplier_witness smallint DEFAULT '0'::smallint NOT NULL,
    supplier_contact character varying(64) COLLATE public.sfjz_ai_ci,
    supplier_phone character varying(64) COLLATE public.sfjz_ai_ci,
    customer_attend_json jsonb,
    internal_attend_json jsonb,
    customer_attend_date date,
    execution_json jsonb,
    witness_result smallint,
    audit_json jsonb,
    audit_result smallint,
    form_json jsonb,
    attachment_json jsonb,
    stage smallint DEFAULT '0'::smallint NOT NULL,
    progress smallint DEFAULT 0 NOT NULL,
    status smallint DEFAULT '0'::smallint NOT NULL,
    version integer DEFAULT 0 NOT NULL,
    del_flag character varying(20) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    create_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    create_user_id bigint,
    create_time timestamp(0) without time zone,
    update_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    update_user_id bigint,
    update_time timestamp(0) without time zone,
    remark character varying(500) COLLATE public.sfjz_ai_ci,
    batch_id character(36) DEFAULT NULL::bpchar,
    witness_status smallint,
    is_over_point smallint DEFAULT 0 NOT NULL,
    CONSTRAINT ck_wn_is_over_point CHECK ((is_over_point = ANY (ARRAY[0, 1]))),
    CONSTRAINT ck_wn_witness_status CHECK ((witness_status = ANY (ARRAY[1, 2]))),
    CONSTRAINT sf_witness_notice_supplier_plan_version_check CHECK (((supplier_plan_version >= 0) AND (supplier_plan_version <= '4294967295'::bigint)))
);


--
-- Name: TABLE sf_witness_notice; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sf_witness_notice IS '见证通知管理';


--
-- Name: COLUMN sf_witness_notice.notice_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.notice_id IS '见证通知ID';


--
-- Name: COLUMN sf_witness_notice.internal_plan_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.internal_plan_id IS '来源厂内见证计划ID；复制草稿为空';


--
-- Name: COLUMN sf_witness_notice.supplier_plan_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.supplier_plan_id IS '供方见证计划ID';


--
-- Name: COLUMN sf_witness_notice.supplier_plan_version; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.supplier_plan_version IS '供方计划内容版本快照';


--
-- Name: COLUMN sf_witness_notice.workflow_instance_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.workflow_instance_id IS '通用流程实例ID';


--
-- Name: COLUMN sf_witness_notice.active_key; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.active_key IS '未删除业务唯一键，逻辑删除时置空';


--
-- Name: COLUMN sf_witness_notice.notice_no; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.notice_no IS '通知单编号';


--
-- Name: COLUMN sf_witness_notice.category_type; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.category_type IS '大分类';


--
-- Name: COLUMN sf_witness_notice.product_type; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.product_type IS '产品类型';


--
-- Name: COLUMN sf_witness_notice.source_product_type; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.source_product_type IS '来源计划实际产品类型快照';


--
-- Name: COLUMN sf_witness_notice.job_no; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.job_no IS '工号';


--
-- Name: COLUMN sf_witness_notice.project_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.project_name IS '项目';


--
-- Name: COLUMN sf_witness_notice.plan_basis; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.plan_basis IS '计划依据';


--
-- Name: COLUMN sf_witness_notice.component_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.component_name IS '见证部件';


--
-- Name: COLUMN sf_witness_notice.supplier_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.supplier_name IS '供方名称';


--
-- Name: COLUMN sf_witness_notice.plan_process; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.plan_process IS '工序';


--
-- Name: COLUMN sf_witness_notice.witness_point; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.witness_point IS '见证点';


--
-- Name: COLUMN sf_witness_notice.planned_witness_date; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.planned_witness_date IS '计划见证日期';


--
-- Name: COLUMN sf_witness_notice.witness_date; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.witness_date IS '见证日期';


--
-- Name: COLUMN sf_witness_notice.notice_work_days; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.notice_work_days IS '提前通知工作日';


--
-- Name: COLUMN sf_witness_notice.notice_date; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.notice_date IS '通知日期';


--
-- Name: COLUMN sf_witness_notice.work_area; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.work_area IS '工区字典值（sf_dict_data.dict_value）';


--
-- Name: COLUMN sf_witness_notice.serial_no; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.serial_no IS '序号';


--
-- Name: COLUMN sf_witness_notice.is_ab; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.is_ab IS '是否AB类';


--
-- Name: COLUMN sf_witness_notice.match_offset; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.match_offset IS '匹配修正天数';


--
-- Name: COLUMN sf_witness_notice.customer_witness; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.customer_witness IS '客户见证：0否 1是';


--
-- Name: COLUMN sf_witness_notice.is_nuclear; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.is_nuclear IS '是否核电：0否 1是';


--
-- Name: COLUMN sf_witness_notice.supplier_witness; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.supplier_witness IS '供方见证：0否 1是';


--
-- Name: COLUMN sf_witness_notice.supplier_contact; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.supplier_contact IS '供方联系人';


--
-- Name: COLUMN sf_witness_notice.supplier_phone; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.supplier_phone IS '供方联系电话';


--
-- Name: COLUMN sf_witness_notice.customer_attend_json; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.customer_attend_json IS '客户出席安排';


--
-- Name: COLUMN sf_witness_notice.internal_attend_json; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.internal_attend_json IS '内部出席安排';


--
-- Name: COLUMN sf_witness_notice.customer_attend_date; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.customer_attend_date IS '客户出席确认日期';


--
-- Name: COLUMN sf_witness_notice.execution_json; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.execution_json IS '见证执行信息';


--
-- Name: COLUMN sf_witness_notice.witness_result; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.witness_result IS '见证结果';


--
-- Name: COLUMN sf_witness_notice.audit_json; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.audit_json IS '审核关闭信息';


--
-- Name: COLUMN sf_witness_notice.audit_result; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.audit_result IS '审核结果';


--
-- Name: COLUMN sf_witness_notice.form_json; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.form_json IS '扩展表单JSON';


--
-- Name: COLUMN sf_witness_notice.attachment_json; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.attachment_json IS '附件JSON';


--
-- Name: COLUMN sf_witness_notice.stage; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.stage IS '阶段（0见证通知信息录入 1客户出席人员安排 2内部出席人员安排 3见证执行信息录入 4审核关闭 5完成）';


--
-- Name: COLUMN sf_witness_notice.progress; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.progress IS '阶段进度百分比（阶段0至5依次为0、20、40、60、80、100；仅真实完成为100）';


--
-- Name: COLUMN sf_witness_notice.status; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.status IS '状态：0草稿 1处理中 2已关闭 3已终止';


--
-- Name: COLUMN sf_witness_notice.version; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.version IS '版本号';


--
-- Name: COLUMN sf_witness_notice.del_flag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.del_flag IS '删除标记：0未删除，删除后写入本行自增主键值';


--
-- Name: COLUMN sf_witness_notice.create_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.create_by IS '创建者';


--
-- Name: COLUMN sf_witness_notice.create_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.create_user_id IS '创建人用户ID';


--
-- Name: COLUMN sf_witness_notice.create_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.create_time IS '创建时间';


--
-- Name: COLUMN sf_witness_notice.update_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.update_by IS '更新者';


--
-- Name: COLUMN sf_witness_notice.update_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.update_user_id IS '更新人用户ID';


--
-- Name: COLUMN sf_witness_notice.update_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.update_time IS '更新时间';


--
-- Name: COLUMN sf_witness_notice.remark; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.remark IS '备注';


--
-- Name: COLUMN sf_witness_notice.batch_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.batch_id IS '本轮见证通知固定批次UUID，空值为非批量通知';


--
-- Name: COLUMN sf_witness_notice.witness_status; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.witness_status IS '厂内审核关闭见证状态：1一次通过、2非一次通过；执行结论仍为witness_result，审核前为空';


--
-- Name: COLUMN sf_witness_notice.is_over_point; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_notice.is_over_point IS '厂内审核关闭是否越点：0否、1是；每张新通知默认否，可由审核办理人编辑';


--
-- Name: sf_witness_notice_notice_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.sf_witness_notice ALTER COLUMN notice_id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.sf_witness_notice_notice_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: sf_witness_point_template; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sf_witness_point_template (
    template_id bigint NOT NULL,
    product_type character varying(100) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    is_nuclear character varying(1) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    component_name character varying(100) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    match_offset integer DEFAULT 0 NOT NULL,
    create_user_id bigint,
    del_flag character varying(20) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    create_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    create_time timestamp(0) without time zone,
    update_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    update_user_id bigint,
    update_time timestamp(0) without time zone,
    remark character varying(500) COLLATE public.sfjz_ai_ci,
    work_area_value character varying(100) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    work_area_name character varying(100) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    plan_process_value character varying(100) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    plan_process_name character varying(255) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    witness_point_value character varying(100) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    witness_point_name character varying(255) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci
);


--
-- Name: TABLE sf_witness_point_template; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sf_witness_point_template IS '见证点模板明细表';


--
-- Name: COLUMN sf_witness_point_template.template_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_point_template.template_id IS '模板明细ID';


--
-- Name: COLUMN sf_witness_point_template.product_type; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_point_template.product_type IS '产品类型';


--
-- Name: COLUMN sf_witness_point_template.is_nuclear; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_point_template.is_nuclear IS '是否核电（Y是 N否）';


--
-- Name: COLUMN sf_witness_point_template.component_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_point_template.component_name IS '部件名称';


--
-- Name: COLUMN sf_witness_point_template.match_offset; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_point_template.match_offset IS '匹配修正天数';


--
-- Name: COLUMN sf_witness_point_template.create_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_point_template.create_user_id IS '创建人用户ID';


--
-- Name: COLUMN sf_witness_point_template.del_flag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_point_template.del_flag IS '删除标记：0未删除，删除后写入本行自增主键值';


--
-- Name: COLUMN sf_witness_point_template.create_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_point_template.create_by IS '创建者';


--
-- Name: COLUMN sf_witness_point_template.create_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_point_template.create_time IS '创建时间';


--
-- Name: COLUMN sf_witness_point_template.update_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_point_template.update_by IS '更新者';


--
-- Name: COLUMN sf_witness_point_template.update_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_point_template.update_user_id IS '更新人用户ID';


--
-- Name: COLUMN sf_witness_point_template.update_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_point_template.update_time IS '更新时间';


--
-- Name: COLUMN sf_witness_point_template.remark; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_point_template.remark IS '备注';


--
-- Name: COLUMN sf_witness_point_template.work_area_value; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_point_template.work_area_value IS '工区字典值';


--
-- Name: COLUMN sf_witness_point_template.work_area_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_point_template.work_area_name IS '工区名称快照';


--
-- Name: COLUMN sf_witness_point_template.plan_process_value; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_point_template.plan_process_value IS '作业计划工序字典值';


--
-- Name: COLUMN sf_witness_point_template.plan_process_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_point_template.plan_process_name IS '作业计划工序名称快照';


--
-- Name: COLUMN sf_witness_point_template.witness_point_value; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_point_template.witness_point_value IS '见证点字典值';


--
-- Name: COLUMN sf_witness_point_template.witness_point_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_witness_point_template.witness_point_name IS '见证点名称快照';


--
-- Name: sf_witness_point_template_template_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.sf_witness_point_template ALTER COLUMN template_id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.sf_witness_point_template_template_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: sf_work_area_staff; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sf_work_area_staff (
    config_id bigint NOT NULL,
    work_area character varying(100) NOT NULL COLLATE public.sfjz_ai_ci,
    sort_order integer DEFAULT 0 NOT NULL,
    status character varying(1) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    create_user_id bigint,
    del_flag character varying(20) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    remark character varying(500) COLLATE public.sfjz_ai_ci,
    create_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    create_time timestamp(0) without time zone,
    update_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    update_user_id bigint,
    update_time timestamp(0) without time zone
);


--
-- Name: TABLE sf_work_area_staff; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sf_work_area_staff IS '工区人员配置主表';


--
-- Name: COLUMN sf_work_area_staff.config_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_area_staff.config_id IS '工区人员配置ID';


--
-- Name: COLUMN sf_work_area_staff.work_area; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_area_staff.work_area IS '工区字典值（sf_dict_data.dict_value）';


--
-- Name: COLUMN sf_work_area_staff.sort_order; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_area_staff.sort_order IS '排序号，数字越小越靠前';


--
-- Name: COLUMN sf_work_area_staff.status; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_area_staff.status IS '状态（0启用 1停用）';


--
-- Name: COLUMN sf_work_area_staff.create_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_area_staff.create_user_id IS '创建人用户ID';


--
-- Name: COLUMN sf_work_area_staff.del_flag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_area_staff.del_flag IS '删除标记：0未删除，删除后写入本行自增主键值';


--
-- Name: COLUMN sf_work_area_staff.remark; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_area_staff.remark IS '备注轻量富文本内容';


--
-- Name: COLUMN sf_work_area_staff.create_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_area_staff.create_by IS '创建者';


--
-- Name: COLUMN sf_work_area_staff.create_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_area_staff.create_time IS '创建时间';


--
-- Name: COLUMN sf_work_area_staff.update_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_area_staff.update_by IS '更新者';


--
-- Name: COLUMN sf_work_area_staff.update_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_area_staff.update_user_id IS '更新人用户ID';


--
-- Name: COLUMN sf_work_area_staff.update_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_area_staff.update_time IS '更新时间';


--
-- Name: sf_work_area_staff_config_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.sf_work_area_staff ALTER COLUMN config_id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.sf_work_area_staff_config_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: sf_work_area_staff_user; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sf_work_area_staff_user (
    rel_id bigint NOT NULL,
    config_id bigint NOT NULL,
    user_id bigint NOT NULL,
    user_name character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    nick_name character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    dept_name character varying(100) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci
);


--
-- Name: TABLE sf_work_area_staff_user; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sf_work_area_staff_user IS '工区关联人员明细表';


--
-- Name: COLUMN sf_work_area_staff_user.rel_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_area_staff_user.rel_id IS '工区人员关联ID';


--
-- Name: COLUMN sf_work_area_staff_user.config_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_area_staff_user.config_id IS '工区人员配置ID';


--
-- Name: COLUMN sf_work_area_staff_user.user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_area_staff_user.user_id IS '用户ID';


--
-- Name: COLUMN sf_work_area_staff_user.user_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_area_staff_user.user_name IS '用户登录名快照';


--
-- Name: COLUMN sf_work_area_staff_user.nick_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_area_staff_user.nick_name IS '用户姓名快照';


--
-- Name: COLUMN sf_work_area_staff_user.dept_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_area_staff_user.dept_name IS '部门名称快照';


--
-- Name: sf_work_area_staff_user_rel_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.sf_work_area_staff_user ALTER COLUMN rel_id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.sf_work_area_staff_user_rel_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: sf_work_contact; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sf_work_contact (
    contact_id bigint NOT NULL,
    contact_no character varying(100) NOT NULL COLLATE public.sfjz_ai_ci,
    contact_scope smallint NOT NULL,
    job_no character varying(100) NOT NULL COLLATE public.sfjz_ai_ci,
    project_name character varying(200) NOT NULL COLLATE public.sfjz_ai_ci,
    internal_plan_id bigint,
    subject character varying(255) NOT NULL COLLATE public.sfjz_ai_ci,
    problem_category smallint NOT NULL,
    involved_dept_json text COLLATE public.sfjz_ai_ci,
    supervision_opinion text NOT NULL COLLATE public.sfjz_ai_ci,
    feedback_attachment_json text COLLATE public.sfjz_ai_ci,
    business_reply_attachment_json text COLLATE public.sfjz_ai_ci,
    del_flag character varying(20) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    revision bigint DEFAULT '0'::bigint NOT NULL,
    remark character varying(500) COLLATE public.sfjz_ai_ci,
    create_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    create_user_id bigint,
    create_time timestamp(0) without time zone,
    update_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    update_user_id bigint,
    update_time timestamp(0) without time zone,
    CONSTRAINT sf_work_contact_contact_scope_check CHECK (((contact_scope >= 0) AND (contact_scope <= 255))),
    CONSTRAINT sf_work_contact_problem_category_check CHECK (((problem_category >= 0) AND (problem_category <= 255))),
    CONSTRAINT sf_work_contact_revision_check CHECK (((revision >= 0) AND (revision <= '4294967295'::bigint)))
);


--
-- Name: TABLE sf_work_contact; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sf_work_contact IS '工作联系单';


--
-- Name: COLUMN sf_work_contact.contact_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact.contact_id IS '工作联系单ID';


--
-- Name: COLUMN sf_work_contact.contact_no; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact.contact_no IS '工作联系单编号';


--
-- Name: COLUMN sf_work_contact.contact_scope; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact.contact_scope IS '联系单范围（0供方 1厂内）';


--
-- Name: COLUMN sf_work_contact.job_no; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact.job_no IS '项目工号';


--
-- Name: COLUMN sf_work_contact.project_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact.project_name IS '项目名称快照';


--
-- Name: COLUMN sf_work_contact.internal_plan_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact.internal_plan_id IS '关联厂内见证计划ID';


--
-- Name: COLUMN sf_work_contact.subject; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact.subject IS '主题';


--
-- Name: COLUMN sf_work_contact.problem_category; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact.problem_category IS '问题分类（0质量 1技术 2管理 3其他）';


--
-- Name: COLUMN sf_work_contact.involved_dept_json; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact.involved_dept_json IS '涉及事业部快照JSON（部门ID和名称）';


--
-- Name: COLUMN sf_work_contact.supervision_opinion; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact.supervision_opinion IS '监造意见';


--
-- Name: COLUMN sf_work_contact.feedback_attachment_json; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact.feedback_attachment_json IS '反馈附件元数据JSON';


--
-- Name: COLUMN sf_work_contact.business_reply_attachment_json; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact.business_reply_attachment_json IS '业务部门回复附件元数据JSON';


--
-- Name: COLUMN sf_work_contact.del_flag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact.del_flag IS '删除标记：0未删除，删除后写入本行自增主键值';


--
-- Name: COLUMN sf_work_contact.revision; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact.revision IS '乐观并发版本号';


--
-- Name: COLUMN sf_work_contact.remark; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact.remark IS '备注';


--
-- Name: COLUMN sf_work_contact.create_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact.create_by IS '创建者';


--
-- Name: COLUMN sf_work_contact.create_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact.create_user_id IS '创建人用户ID';


--
-- Name: COLUMN sf_work_contact.create_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact.create_time IS '创建时间';


--
-- Name: COLUMN sf_work_contact.update_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact.update_by IS '更新者';


--
-- Name: COLUMN sf_work_contact.update_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact.update_user_id IS '更新人用户ID';


--
-- Name: COLUMN sf_work_contact.update_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact.update_time IS '更新时间';


--
-- Name: sf_work_contact_attachment_receipt; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sf_work_contact_attachment_receipt (
    receipt_id bigint NOT NULL,
    file_name character varying(500) NOT NULL COLLATE public.sfjz_ai_ci,
    original_name character varying(255) NOT NULL COLLATE public.sfjz_ai_ci,
    file_size numeric(20,0) NOT NULL,
    uploader_user_id bigint NOT NULL,
    uploader_name character varying(100) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    del_flag character varying(20) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    create_by character varying(64) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    create_user_id bigint,
    create_time timestamp(0) without time zone NOT NULL,
    CONSTRAINT sf_work_contact_attachment_receipt_file_size_check CHECK (((file_size >= (0)::numeric) AND (file_size <= '18446744073709551615'::numeric)))
);


--
-- Name: TABLE sf_work_contact_attachment_receipt; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sf_work_contact_attachment_receipt IS '工作联系单附件上传归属回执';


--
-- Name: COLUMN sf_work_contact_attachment_receipt.receipt_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact_attachment_receipt.receipt_id IS '附件上传回执ID';


--
-- Name: COLUMN sf_work_contact_attachment_receipt.file_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact_attachment_receipt.file_name IS '服务器文件路径';


--
-- Name: COLUMN sf_work_contact_attachment_receipt.original_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact_attachment_receipt.original_name IS '原始文件名';


--
-- Name: COLUMN sf_work_contact_attachment_receipt.file_size; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact_attachment_receipt.file_size IS '文件大小（字节）';


--
-- Name: COLUMN sf_work_contact_attachment_receipt.uploader_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact_attachment_receipt.uploader_user_id IS '上传用户ID';


--
-- Name: COLUMN sf_work_contact_attachment_receipt.uploader_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact_attachment_receipt.uploader_name IS '上传人名称快照';


--
-- Name: COLUMN sf_work_contact_attachment_receipt.del_flag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact_attachment_receipt.del_flag IS '删除标志 0存在 2删除';


--
-- Name: COLUMN sf_work_contact_attachment_receipt.create_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact_attachment_receipt.create_by IS '创建者';


--
-- Name: COLUMN sf_work_contact_attachment_receipt.create_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact_attachment_receipt.create_user_id IS '创建人用户ID';


--
-- Name: COLUMN sf_work_contact_attachment_receipt.create_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact_attachment_receipt.create_time IS '创建时间';


--
-- Name: sf_work_contact_attachment_receipt_receipt_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.sf_work_contact_attachment_receipt ALTER COLUMN receipt_id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.sf_work_contact_attachment_receipt_receipt_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: sf_work_contact_contact_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.sf_work_contact ALTER COLUMN contact_id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.sf_work_contact_contact_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: sf_work_contact_dqt_source; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sf_work_contact_dqt_source (
    relation_id bigint NOT NULL,
    upload_id bigint NOT NULL,
    contact_id bigint NOT NULL,
    relation_type smallint NOT NULL,
    del_flag character varying(20) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    attachment_action character varying(32) COLLATE public.sfjz_ai_ci,
    original_attachment_json text COLLATE public.sfjz_ai_ci,
    result_attachment_json text COLLATE public.sfjz_ai_ci,
    operator_user_id bigint,
    active_upload_id bigint GENERATED ALWAYS AS (
CASE
    WHEN ((del_flag)::text = '0'::text) THEN upload_id
    ELSE NULL::bigint
END) STORED,
    create_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    create_user_id bigint,
    create_time timestamp(0) without time zone,
    update_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    update_user_id bigint,
    update_time timestamp(0) without time zone,
    CONSTRAINT sf_work_contact_dqt_source_relation_type_check CHECK (((relation_type >= 0) AND (relation_type <= 255)))
);


--
-- Name: TABLE sf_work_contact_dqt_source; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sf_work_contact_dqt_source IS '工作联系单电气通来源关系';


--
-- Name: COLUMN sf_work_contact_dqt_source.relation_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact_dqt_source.relation_id IS '来源关系ID';


--
-- Name: COLUMN sf_work_contact_dqt_source.upload_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact_dqt_source.upload_id IS '电气通上传记录ID';


--
-- Name: COLUMN sf_work_contact_dqt_source.contact_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact_dqt_source.contact_id IS '内部联系单ID';


--
-- Name: COLUMN sf_work_contact_dqt_source.relation_type; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact_dqt_source.relation_type IS '关系类型（1据此创建；其他类型由后续话题扩展）';


--
-- Name: COLUMN sf_work_contact_dqt_source.del_flag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact_dqt_source.del_flag IS '删除标记：0未删除，删除后写入本行自增主键值';


--
-- Name: COLUMN sf_work_contact_dqt_source.attachment_action; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact_dqt_source.attachment_action IS '来源附件处理结果';


--
-- Name: COLUMN sf_work_contact_dqt_source.original_attachment_json; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact_dqt_source.original_attachment_json IS '来源附件快照';


--
-- Name: COLUMN sf_work_contact_dqt_source.result_attachment_json; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact_dqt_source.result_attachment_json IS '反馈附件结果快照';


--
-- Name: COLUMN sf_work_contact_dqt_source.operator_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact_dqt_source.operator_user_id IS '附件处理操作人ID';


--
-- Name: COLUMN sf_work_contact_dqt_source.active_upload_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact_dqt_source.active_upload_id IS '有效上传记录唯一键';


--
-- Name: COLUMN sf_work_contact_dqt_source.create_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact_dqt_source.create_by IS '创建者';


--
-- Name: COLUMN sf_work_contact_dqt_source.create_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact_dqt_source.create_user_id IS '创建人用户ID';


--
-- Name: COLUMN sf_work_contact_dqt_source.create_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact_dqt_source.create_time IS '创建时间';


--
-- Name: COLUMN sf_work_contact_dqt_source.update_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact_dqt_source.update_by IS '更新者';


--
-- Name: COLUMN sf_work_contact_dqt_source.update_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact_dqt_source.update_user_id IS '更新人用户ID';


--
-- Name: COLUMN sf_work_contact_dqt_source.update_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sf_work_contact_dqt_source.update_time IS '更新时间';


--
-- Name: sf_work_contact_dqt_source_relation_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.sf_work_contact_dqt_source ALTER COLUMN relation_id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.sf_work_contact_dqt_source_relation_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: sys_workflow_config; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sys_workflow_config (
    config_id bigint NOT NULL,
    flow_code character varying(32) NOT NULL COLLATE public.sfjz_ai_ci,
    flow_name character varying(100) NOT NULL COLLATE public.sfjz_ai_ci,
    form_type bigint NOT NULL,
    form_key smallint NOT NULL,
    version character varying(32) NOT NULL COLLATE public.sfjz_ai_ci,
    manager_user_id bigint,
    manager_user_name character varying(100) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    status smallint DEFAULT '1'::smallint NOT NULL,
    config_json text COLLATE public.sfjz_ai_ci,
    config_fingerprint character varying(255) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    del_flag character varying(20) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    create_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    create_user_id bigint,
    create_time timestamp(0) without time zone,
    update_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    update_user_id bigint,
    update_time timestamp(0) without time zone,
    remark character varying(1000) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    CONSTRAINT sys_workflow_config_form_key_check CHECK (((form_key >= 0) AND (form_key <= 255))),
    CONSTRAINT sys_workflow_config_status_check CHECK (((status >= 0) AND (status <= 255)))
);


--
-- Name: TABLE sys_workflow_config; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sys_workflow_config IS '流程配置表';


--
-- Name: COLUMN sys_workflow_config.config_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_config.config_id IS '流程配置ID';


--
-- Name: COLUMN sys_workflow_config.flow_code; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_config.flow_code IS '流程编码';


--
-- Name: COLUMN sys_workflow_config.flow_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_config.flow_name IS '流程名称';


--
-- Name: COLUMN sys_workflow_config.form_type; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_config.form_type IS '关联菜单ID';


--
-- Name: COLUMN sys_workflow_config.form_key; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_config.form_key IS '业务表单编码（0核电质量计划 1工作联系单 2质量监督放行 3RCA 4见证通知管理 5厂内见证计划）';


--
-- Name: COLUMN sys_workflow_config.version; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_config.version IS '版本号';


--
-- Name: COLUMN sys_workflow_config.manager_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_config.manager_user_id IS '流程管理员ID';


--
-- Name: COLUMN sys_workflow_config.manager_user_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_config.manager_user_name IS '流程管理员';


--
-- Name: COLUMN sys_workflow_config.status; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_config.status IS '状态（0启用 1停用）';


--
-- Name: COLUMN sys_workflow_config.config_json; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_config.config_json IS '流程运行配置JSON';


--
-- Name: COLUMN sys_workflow_config.config_fingerprint; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_config.config_fingerprint IS '配置指纹';


--
-- Name: COLUMN sys_workflow_config.del_flag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_config.del_flag IS '删除标记：0未删除，删除后写入本行自增主键值';


--
-- Name: COLUMN sys_workflow_config.create_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_config.create_by IS '创建者';


--
-- Name: COLUMN sys_workflow_config.create_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_config.create_user_id IS '创建人用户ID';


--
-- Name: COLUMN sys_workflow_config.create_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_config.create_time IS '创建时间';


--
-- Name: COLUMN sys_workflow_config.update_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_config.update_by IS '更新者';


--
-- Name: COLUMN sys_workflow_config.update_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_config.update_user_id IS '更新人用户ID';


--
-- Name: COLUMN sys_workflow_config.update_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_config.update_time IS '更新时间';


--
-- Name: COLUMN sys_workflow_config.remark; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_config.remark IS '备注';


--
-- Name: sys_workflow_config_config_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.sys_workflow_config ALTER COLUMN config_id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.sys_workflow_config_config_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: sys_workflow_config_snapshot; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sys_workflow_config_snapshot (
    snapshot_id bigint NOT NULL,
    config_id bigint NOT NULL,
    flow_code character varying(32) NOT NULL COLLATE public.sfjz_ai_ci,
    flow_name character varying(100) NOT NULL COLLATE public.sfjz_ai_ci,
    form_type bigint NOT NULL,
    form_key smallint NOT NULL,
    version character varying(32) NOT NULL COLLATE public.sfjz_ai_ci,
    manager_user_id bigint,
    manager_user_name character varying(100) DEFAULT ''::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    config_fingerprint character varying(255) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    config_snapshot text COLLATE public.sfjz_ai_ci,
    del_flag character varying(20) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    create_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    create_user_id bigint,
    create_time timestamp(0) without time zone,
    remark character varying(1000) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    CONSTRAINT sys_workflow_config_snapshot_form_key_check CHECK (((form_key >= 0) AND (form_key <= 255)))
);


--
-- Name: TABLE sys_workflow_config_snapshot; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sys_workflow_config_snapshot IS '流程配置发布快照表';


--
-- Name: COLUMN sys_workflow_config_snapshot.snapshot_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_config_snapshot.snapshot_id IS '流程配置发布快照ID';


--
-- Name: COLUMN sys_workflow_config_snapshot.config_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_config_snapshot.config_id IS '流程配置ID';


--
-- Name: COLUMN sys_workflow_config_snapshot.flow_code; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_config_snapshot.flow_code IS '流程编码';


--
-- Name: COLUMN sys_workflow_config_snapshot.flow_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_config_snapshot.flow_name IS '流程名称';


--
-- Name: COLUMN sys_workflow_config_snapshot.form_type; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_config_snapshot.form_type IS '关联菜单ID';


--
-- Name: COLUMN sys_workflow_config_snapshot.form_key; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_config_snapshot.form_key IS '业务表单编码（0核电质量计划 1工作联系单 2质量监督放行 3RCA 4见证通知管理 5厂内见证计划）';


--
-- Name: COLUMN sys_workflow_config_snapshot.version; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_config_snapshot.version IS '流程版本';


--
-- Name: COLUMN sys_workflow_config_snapshot.manager_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_config_snapshot.manager_user_id IS '流程管理员ID';


--
-- Name: COLUMN sys_workflow_config_snapshot.manager_user_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_config_snapshot.manager_user_name IS '流程管理员';


--
-- Name: COLUMN sys_workflow_config_snapshot.config_fingerprint; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_config_snapshot.config_fingerprint IS '配置指纹';


--
-- Name: COLUMN sys_workflow_config_snapshot.config_snapshot; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_config_snapshot.config_snapshot IS '流程配置快照JSON';


--
-- Name: COLUMN sys_workflow_config_snapshot.del_flag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_config_snapshot.del_flag IS '删除标志 0存在 2删除';


--
-- Name: COLUMN sys_workflow_config_snapshot.create_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_config_snapshot.create_by IS '创建者';


--
-- Name: COLUMN sys_workflow_config_snapshot.create_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_config_snapshot.create_user_id IS '创建人用户ID';


--
-- Name: COLUMN sys_workflow_config_snapshot.create_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_config_snapshot.create_time IS '创建时间';


--
-- Name: COLUMN sys_workflow_config_snapshot.remark; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_config_snapshot.remark IS '备注';


--
-- Name: sys_workflow_config_snapshot_snapshot_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.sys_workflow_config_snapshot ALTER COLUMN snapshot_id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.sys_workflow_config_snapshot_snapshot_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: sys_workflow_instance; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sys_workflow_instance (
    instance_id bigint NOT NULL,
    config_id bigint NOT NULL,
    flow_code character varying(32) NOT NULL COLLATE public.sfjz_ai_ci,
    flow_name character varying(100) NOT NULL COLLATE public.sfjz_ai_ci,
    form_type bigint NOT NULL,
    form_key smallint NOT NULL,
    version character varying(32) NOT NULL COLLATE public.sfjz_ai_ci,
    business_id bigint NOT NULL,
    business_no character varying(100) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    current_node_index integer DEFAULT 0 NOT NULL,
    current_node_code character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    current_node_round integer DEFAULT 1 NOT NULL,
    current_node_name character varying(100) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    current_node_type smallint,
    current_node_role character varying(100) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    current_assignee character varying(500) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    current_assignee_name character varying(500) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    current_action character varying(50) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    instance_status smallint DEFAULT '0'::smallint NOT NULL,
    history_complete smallint DEFAULT '1'::smallint NOT NULL,
    config_snapshot text COLLATE public.sfjz_ai_ci,
    rollback_context_json text COLLATE public.sfjz_ai_ci,
    del_flag character varying(20) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    create_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    create_user_id bigint,
    create_time timestamp(0) without time zone,
    update_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    update_user_id bigint,
    update_time timestamp(0) without time zone,
    remark character varying(500) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    CONSTRAINT sys_workflow_instance_current_node_type_check CHECK (((current_node_type >= 0) AND (current_node_type <= 255))),
    CONSTRAINT sys_workflow_instance_form_key_check CHECK (((form_key >= 0) AND (form_key <= 255))),
    CONSTRAINT sys_workflow_instance_history_complete_check CHECK (((history_complete >= 0) AND (history_complete <= 255))),
    CONSTRAINT sys_workflow_instance_instance_status_check CHECK (((instance_status >= 0) AND (instance_status <= 255)))
);


--
-- Name: TABLE sys_workflow_instance; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sys_workflow_instance IS '流程实例表';


--
-- Name: COLUMN sys_workflow_instance.instance_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_instance.instance_id IS '流程实例ID';


--
-- Name: COLUMN sys_workflow_instance.config_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_instance.config_id IS '流程配置ID';


--
-- Name: COLUMN sys_workflow_instance.flow_code; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_instance.flow_code IS '流程编码';


--
-- Name: COLUMN sys_workflow_instance.flow_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_instance.flow_name IS '流程名称';


--
-- Name: COLUMN sys_workflow_instance.form_type; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_instance.form_type IS '关联菜单ID';


--
-- Name: COLUMN sys_workflow_instance.form_key; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_instance.form_key IS '业务表单编码（0核电质量计划 1工作联系单 2质量监督放行 3RCA 4见证通知管理 5厂内见证计划）';


--
-- Name: COLUMN sys_workflow_instance.version; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_instance.version IS '流程版本';


--
-- Name: COLUMN sys_workflow_instance.business_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_instance.business_id IS '业务主键';


--
-- Name: COLUMN sys_workflow_instance.business_no; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_instance.business_no IS '业务单号';


--
-- Name: COLUMN sys_workflow_instance.current_node_index; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_instance.current_node_index IS '当前节点序号';


--
-- Name: COLUMN sys_workflow_instance.current_node_code; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_instance.current_node_code IS '当前节点稳定编码';


--
-- Name: COLUMN sys_workflow_instance.current_node_round; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_instance.current_node_round IS '当前节点办理轮次';


--
-- Name: COLUMN sys_workflow_instance.current_node_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_instance.current_node_name IS '当前节点名称';


--
-- Name: COLUMN sys_workflow_instance.current_node_type; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_instance.current_node_type IS '当前节点类型（0填报 1审批 2抄送 3结束）';


--
-- Name: COLUMN sys_workflow_instance.current_node_role; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_instance.current_node_role IS '当前节点角色';


--
-- Name: COLUMN sys_workflow_instance.current_assignee; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_instance.current_assignee IS '当前办理人编码快照';


--
-- Name: COLUMN sys_workflow_instance.current_assignee_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_instance.current_assignee_name IS '当前办理人名称快照';


--
-- Name: COLUMN sys_workflow_instance.current_action; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_instance.current_action IS '最近动作';


--
-- Name: COLUMN sys_workflow_instance.instance_status; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_instance.instance_status IS '实例状态（0运行中 1已完成 2已拒绝 3异常终止 4已取消）';


--
-- Name: COLUMN sys_workflow_instance.history_complete; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_instance.history_complete IS '历史是否完整（0否 1是）';


--
-- Name: COLUMN sys_workflow_instance.config_snapshot; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_instance.config_snapshot IS '流程配置快照JSON';


--
-- Name: COLUMN sys_workflow_instance.rollback_context_json; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_instance.rollback_context_json IS '当前有效回退上下文JSON';


--
-- Name: COLUMN sys_workflow_instance.del_flag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_instance.del_flag IS '删除标记：0未删除，删除后写入本行自增主键值';


--
-- Name: COLUMN sys_workflow_instance.create_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_instance.create_by IS '创建者';


--
-- Name: COLUMN sys_workflow_instance.create_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_instance.create_user_id IS '创建人用户ID';


--
-- Name: COLUMN sys_workflow_instance.create_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_instance.create_time IS '创建时间';


--
-- Name: COLUMN sys_workflow_instance.update_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_instance.update_by IS '更新者';


--
-- Name: COLUMN sys_workflow_instance.update_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_instance.update_user_id IS '更新人用户ID';


--
-- Name: COLUMN sys_workflow_instance.update_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_instance.update_time IS '更新时间';


--
-- Name: COLUMN sys_workflow_instance.remark; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_instance.remark IS '备注';


--
-- Name: sys_workflow_instance_instance_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.sys_workflow_instance ALTER COLUMN instance_id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.sys_workflow_instance_instance_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: sys_workflow_log; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sys_workflow_log (
    log_id bigint NOT NULL,
    instance_id bigint NOT NULL,
    task_id bigint,
    config_id bigint NOT NULL,
    flow_code character varying(32) NOT NULL COLLATE public.sfjz_ai_ci,
    flow_name character varying(100) NOT NULL COLLATE public.sfjz_ai_ci,
    flow_version character varying(32) NOT NULL COLLATE public.sfjz_ai_ci,
    form_key smallint NOT NULL,
    business_id bigint NOT NULL,
    business_no character varying(100) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    node_round integer NOT NULL,
    node_index integer NOT NULL,
    node_code character varying(64) NOT NULL COLLATE public.sfjz_ai_ci,
    node_name character varying(100) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    node_type smallint,
    to_node_code character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    to_node_name character varying(100) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    operator_type smallint DEFAULT '0'::smallint NOT NULL,
    operator_user_id bigint,
    operator_user_name character varying(100) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    operator_role_id bigint,
    operator_role_name character varying(100) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    event_type integer NOT NULL,
    result_type smallint NOT NULL,
    process_content character varying(2000) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    opinion character varying(1000) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    detail_json text COLLATE public.sfjz_ai_ci,
    record_type smallint DEFAULT '0'::smallint NOT NULL,
    operate_time timestamp(0) without time zone NOT NULL,
    create_time timestamp(0) without time zone NOT NULL,
    del_flag character varying(20) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    CONSTRAINT sys_workflow_log_event_type_check CHECK (((event_type >= 0) AND (event_type <= 65535))),
    CONSTRAINT sys_workflow_log_form_key_check CHECK (((form_key >= 0) AND (form_key <= 255))),
    CONSTRAINT sys_workflow_log_node_type_check CHECK (((node_type >= 0) AND (node_type <= 255))),
    CONSTRAINT sys_workflow_log_operator_type_check CHECK (((operator_type >= 0) AND (operator_type <= 255))),
    CONSTRAINT sys_workflow_log_record_type_check CHECK (((record_type >= 0) AND (record_type <= 255))),
    CONSTRAINT sys_workflow_log_result_type_check CHECK (((result_type >= 0) AND (result_type <= 255)))
);


--
-- Name: TABLE sys_workflow_log; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sys_workflow_log IS '流程流转日志表';


--
-- Name: COLUMN sys_workflow_log.log_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_log.log_id IS '流程日志ID';


--
-- Name: COLUMN sys_workflow_log.instance_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_log.instance_id IS '流程实例ID';


--
-- Name: COLUMN sys_workflow_log.task_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_log.task_id IS '关联流程任务ID，系统事件可为空';


--
-- Name: COLUMN sys_workflow_log.config_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_log.config_id IS '流程配置ID快照';


--
-- Name: COLUMN sys_workflow_log.flow_code; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_log.flow_code IS '流程编码快照';


--
-- Name: COLUMN sys_workflow_log.flow_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_log.flow_name IS '流程名称快照';


--
-- Name: COLUMN sys_workflow_log.flow_version; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_log.flow_version IS '流程版本快照';


--
-- Name: COLUMN sys_workflow_log.form_key; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_log.form_key IS '业务表单编码';


--
-- Name: COLUMN sys_workflow_log.business_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_log.business_id IS '业务主键';


--
-- Name: COLUMN sys_workflow_log.business_no; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_log.business_no IS '业务单号快照';


--
-- Name: COLUMN sys_workflow_log.node_round; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_log.node_round IS '节点办理轮次';


--
-- Name: COLUMN sys_workflow_log.node_index; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_log.node_index IS '处理节点序号';


--
-- Name: COLUMN sys_workflow_log.node_code; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_log.node_code IS '处理节点稳定编码';


--
-- Name: COLUMN sys_workflow_log.node_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_log.node_name IS '处理节点名称快照';


--
-- Name: COLUMN sys_workflow_log.node_type; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_log.node_type IS '节点类型（0填报 1审批 2抄送 3结束）';


--
-- Name: COLUMN sys_workflow_log.to_node_code; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_log.to_node_code IS '流转目标节点编码';


--
-- Name: COLUMN sys_workflow_log.to_node_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_log.to_node_name IS '流转目标节点名称快照';


--
-- Name: COLUMN sys_workflow_log.operator_type; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_log.operator_type IS '处理主体（0用户 1系统）';


--
-- Name: COLUMN sys_workflow_log.operator_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_log.operator_user_id IS '处理人用户ID';


--
-- Name: COLUMN sys_workflow_log.operator_user_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_log.operator_user_name IS '处理人名称快照';


--
-- Name: COLUMN sys_workflow_log.operator_role_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_log.operator_role_id IS '处理人角色ID快照';


--
-- Name: COLUMN sys_workflow_log.operator_role_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_log.operator_role_name IS '处理人角色名称快照';


--
-- Name: COLUMN sys_workflow_log.event_type; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_log.event_type IS '处理事件（0发起 1提交 2审批 3退回 4撤回 5转办 6加签 7抄送 8沟通 9上传 10下载 11打印 12生成通知单 13关闭 14系统取消 15系统办结 16终止）';


--
-- Name: COLUMN sys_workflow_log.result_type; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_log.result_type IS '处理结果（0已处理 1已流转 2已退回 3已取消 4已办结 5异常终止）';


--
-- Name: COLUMN sys_workflow_log.process_content; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_log.process_content IS '处理内容或业务摘要';


--
-- Name: COLUMN sys_workflow_log.opinion; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_log.opinion IS '处理意见';


--
-- Name: COLUMN sys_workflow_log.detail_json; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_log.detail_json IS '业务扩展信息JSON，不保存整份业务表单快照';


--
-- Name: COLUMN sys_workflow_log.record_type; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_log.record_type IS '记录来源（0实时记录 1历史迁移）';


--
-- Name: COLUMN sys_workflow_log.operate_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_log.operate_time IS '处理时间';


--
-- Name: COLUMN sys_workflow_log.create_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_log.create_time IS '日志入库时间';


--
-- Name: COLUMN sys_workflow_log.del_flag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_log.del_flag IS '删除标记：0未删除，删除后写入本行自增主键值';


--
-- Name: sys_workflow_log_log_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.sys_workflow_log ALTER COLUMN log_id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.sys_workflow_log_log_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: sys_workflow_message; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sys_workflow_message (
    message_id bigint NOT NULL,
    instance_id bigint NOT NULL,
    config_id bigint,
    form_key integer,
    business_id bigint,
    business_no character varying(100) COLLATE public.sfjz_ai_ci,
    node_round integer,
    node_index integer,
    node_code character varying(100) COLLATE public.sfjz_ai_ci,
    node_name character varying(100) COLLATE public.sfjz_ai_ci,
    root_message_id bigint,
    reply_to_message_id bigint,
    sender_user_id bigint,
    sender_user_name character varying(100) COLLATE public.sfjz_ai_ci,
    content character varying(1000) NOT NULL COLLATE public.sfjz_ai_ci,
    attachment_json text COLLATE public.sfjz_ai_ci,
    del_flag character varying(20) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    create_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    create_user_id bigint,
    create_time timestamp(0) without time zone
);


--
-- Name: TABLE sys_workflow_message; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sys_workflow_message IS '流程沟通留言表';


--
-- Name: COLUMN sys_workflow_message.message_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_message.message_id IS '留言ID';


--
-- Name: COLUMN sys_workflow_message.instance_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_message.instance_id IS '流程实例ID';


--
-- Name: COLUMN sys_workflow_message.config_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_message.config_id IS '流程配置ID';


--
-- Name: COLUMN sys_workflow_message.form_key; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_message.form_key IS '业务表单编码';


--
-- Name: COLUMN sys_workflow_message.business_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_message.business_id IS '业务主键';


--
-- Name: COLUMN sys_workflow_message.business_no; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_message.business_no IS '业务单号';


--
-- Name: COLUMN sys_workflow_message.node_round; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_message.node_round IS '节点轮次';


--
-- Name: COLUMN sys_workflow_message.node_index; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_message.node_index IS '节点序号';


--
-- Name: COLUMN sys_workflow_message.node_code; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_message.node_code IS '节点编码';


--
-- Name: COLUMN sys_workflow_message.node_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_message.node_name IS '节点名称';


--
-- Name: COLUMN sys_workflow_message.root_message_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_message.root_message_id IS 'root communication message id';


--
-- Name: COLUMN sys_workflow_message.reply_to_message_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_message.reply_to_message_id IS 'reply target message id';


--
-- Name: COLUMN sys_workflow_message.sender_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_message.sender_user_id IS '发送人ID';


--
-- Name: COLUMN sys_workflow_message.sender_user_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_message.sender_user_name IS '发送人名称';


--
-- Name: COLUMN sys_workflow_message.content; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_message.content IS '留言内容';


--
-- Name: COLUMN sys_workflow_message.attachment_json; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_message.attachment_json IS '附件JSON';


--
-- Name: COLUMN sys_workflow_message.del_flag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_message.del_flag IS '删除标记：0未删除，删除后写入本行自增主键值';


--
-- Name: COLUMN sys_workflow_message.create_by; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_message.create_by IS '创建者';


--
-- Name: COLUMN sys_workflow_message.create_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_message.create_user_id IS '创建人用户ID';


--
-- Name: COLUMN sys_workflow_message.create_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_message.create_time IS '创建时间';


--
-- Name: sys_workflow_message_message_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.sys_workflow_message ALTER COLUMN message_id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.sys_workflow_message_message_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: sys_workflow_message_recipient; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sys_workflow_message_recipient (
    recipient_id bigint NOT NULL,
    message_id bigint NOT NULL,
    instance_id bigint NOT NULL,
    recipient_user_id bigint NOT NULL,
    recipient_user_name character varying(100) COLLATE public.sfjz_ai_ci,
    read_status smallint DEFAULT '0'::smallint,
    notify_time timestamp(0) without time zone,
    read_time timestamp(0) without time zone,
    del_flag character varying(20) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    create_time timestamp(0) without time zone,
    handle_status smallint DEFAULT 0 NOT NULL,
    handle_time timestamp without time zone,
    reply_message_id bigint
);


--
-- Name: TABLE sys_workflow_message_recipient; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sys_workflow_message_recipient IS '流程沟通留言接收人表';


--
-- Name: COLUMN sys_workflow_message_recipient.recipient_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_message_recipient.recipient_id IS '留言接收ID';


--
-- Name: COLUMN sys_workflow_message_recipient.message_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_message_recipient.message_id IS '留言ID';


--
-- Name: COLUMN sys_workflow_message_recipient.instance_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_message_recipient.instance_id IS '流程实例ID';


--
-- Name: COLUMN sys_workflow_message_recipient.recipient_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_message_recipient.recipient_user_id IS '接收人ID';


--
-- Name: COLUMN sys_workflow_message_recipient.recipient_user_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_message_recipient.recipient_user_name IS '接收人名称';


--
-- Name: COLUMN sys_workflow_message_recipient.read_status; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_message_recipient.read_status IS '阅读状态 0未读 1已读';


--
-- Name: COLUMN sys_workflow_message_recipient.notify_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_message_recipient.notify_time IS '通知时间';


--
-- Name: COLUMN sys_workflow_message_recipient.read_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_message_recipient.read_time IS '阅读时间';


--
-- Name: COLUMN sys_workflow_message_recipient.del_flag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_message_recipient.del_flag IS '删除标记：0未删除，删除后写入本行自增主键值';


--
-- Name: COLUMN sys_workflow_message_recipient.create_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_message_recipient.create_time IS '创建时间';


--
-- Name: COLUMN sys_workflow_message_recipient.handle_status; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_message_recipient.handle_status IS '沟通办理状态：0待回复、1已办理、2流程结束归档';


--
-- Name: COLUMN sys_workflow_message_recipient.handle_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_message_recipient.handle_time IS '本人回复完成或流程结束归档时间；历史已读沿用阅读时间';


--
-- Name: COLUMN sys_workflow_message_recipient.reply_message_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_message_recipient.reply_message_id IS '实际完成本条待办的回复消息ID；历史已读及自动归档为空';


--
-- Name: sys_workflow_message_recipient_recipient_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.sys_workflow_message_recipient ALTER COLUMN recipient_id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.sys_workflow_message_recipient_recipient_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: sys_workflow_task; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sys_workflow_task (
    task_id bigint NOT NULL,
    instance_id bigint NOT NULL,
    record_type smallint DEFAULT '0'::smallint NOT NULL,
    node_round integer NOT NULL,
    node_index integer NOT NULL,
    node_code character varying(64) NOT NULL COLLATE public.sfjz_ai_ci,
    node_name character varying(100) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    sign_mode smallint DEFAULT '0'::smallint NOT NULL,
    assignee_user_id bigint,
    assignee_user_name character varying(100) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    assignee_role_id bigint,
    assignee_role_name character varying(100) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    task_status smallint DEFAULT '0'::smallint NOT NULL,
    action_code character varying(50) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    notice_kind character varying(50) GENERATED ALWAYS AS (
CASE
    WHEN (record_type = 2) THEN COALESCE(action_code, ''::character varying)
    ELSE ''::character varying
END) STORED COLLATE public.sfjz_ai_ci,
    opinion character varying(1000) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    to_node_code character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    to_node_name character varying(100) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    operate_time timestamp(0) without time zone,
    notify_time timestamp(0) without time zone,
    notify_status smallint DEFAULT '1'::smallint NOT NULL,
    read_status smallint DEFAULT '0'::smallint NOT NULL,
    read_time timestamp(0) without time zone,
    form_key smallint,
    due_time timestamp(0) without time zone,
    due_soon_time timestamp(0) without time zone,
    deadline_remind_stage smallint DEFAULT '0'::smallint NOT NULL,
    remark character varying(500) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    create_time timestamp(0) without time zone,
    update_by character varying(64) DEFAULT ''::character varying COLLATE public.sfjz_ai_ci,
    update_user_id bigint,
    update_time timestamp(0) without time zone,
    del_flag character varying(20) DEFAULT '0'::character varying NOT NULL COLLATE public.sfjz_ai_ci,
    notice_enabled smallint DEFAULT 1 NOT NULL,
    CONSTRAINT ck_workflow_task_notice_enabled CHECK ((notice_enabled = ANY (ARRAY[0, 1]))),
    CONSTRAINT sys_workflow_task_deadline_remind_stage_check CHECK (((deadline_remind_stage >= 0) AND (deadline_remind_stage <= 255))),
    CONSTRAINT sys_workflow_task_form_key_check CHECK (((form_key >= 0) AND (form_key <= 255))),
    CONSTRAINT sys_workflow_task_notify_status_check CHECK (((notify_status >= 0) AND (notify_status <= 255))),
    CONSTRAINT sys_workflow_task_read_status_check CHECK (((read_status >= 0) AND (read_status <= 255))),
    CONSTRAINT sys_workflow_task_record_type_check CHECK (((record_type >= 0) AND (record_type <= 255))),
    CONSTRAINT sys_workflow_task_sign_mode_check CHECK (((sign_mode >= 0) AND (sign_mode <= 255))),
    CONSTRAINT sys_workflow_task_task_status_check CHECK (((task_status >= 0) AND (task_status <= 255)))
);


--
-- Name: TABLE sys_workflow_task; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sys_workflow_task IS '流程节点用户待办任务表';


--
-- Name: COLUMN sys_workflow_task.task_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_task.task_id IS '流程任务ID';


--
-- Name: COLUMN sys_workflow_task.instance_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_task.instance_id IS '流程实例ID';


--
-- Name: COLUMN sys_workflow_task.record_type; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_task.record_type IS '记录类型（0办理任务 1迁移基线 2通知：抄送或协填）';


--
-- Name: COLUMN sys_workflow_task.sign_mode; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_task.sign_mode IS '节点模式（0或签 1会签）';


--
-- Name: COLUMN sys_workflow_task.task_status; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_task.task_status IS '任务状态（0待办 1已办 2已退回 3已取消）';


--
-- Name: COLUMN sys_workflow_task.notice_kind; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_task.notice_kind IS '通知类型，区分同轮抄送和协填';


--
-- Name: COLUMN sys_workflow_task.notify_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_task.notify_time IS '待办通知时间';


--
-- Name: COLUMN sys_workflow_task.notify_status; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_task.notify_status IS '0待激活 1已激活';


--
-- Name: COLUMN sys_workflow_task.read_status; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_task.read_status IS '通知阅读状态（0未读 1已读）';


--
-- Name: COLUMN sys_workflow_task.read_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_task.read_time IS '通知阅读时间';


--
-- Name: COLUMN sys_workflow_task.form_key; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_task.form_key IS '????????????????????';


--
-- Name: COLUMN sys_workflow_task.due_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_task.due_time IS '逾期开始时间，按待办发出时间和节点办理时限派生';


--
-- Name: COLUMN sys_workflow_task.due_soon_time; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_task.due_soon_time IS '临期开始时间，按待办发出时间、节点办理时限和临期提前天数派生';


--
-- Name: COLUMN sys_workflow_task.deadline_remind_stage; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_task.deadline_remind_stage IS '0未临期 1临期 2逾期';


--
-- Name: COLUMN sys_workflow_task.update_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_task.update_user_id IS '更新人用户ID';


--
-- Name: COLUMN sys_workflow_task.del_flag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_task.del_flag IS '删除标记：0未删除，删除后写入本行自增主键值';


--
-- Name: COLUMN sys_workflow_task.notice_enabled; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_workflow_task.notice_enabled IS '是否展示待办及发送提醒（0否 1是），不参与办理权限校验';


--
-- Name: sys_workflow_task_task_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.sys_workflow_task ALTER COLUMN task_id ADD GENERATED BY DEFAULT AS IDENTITY (
    SEQUENCE NAME public.sys_workflow_task_task_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- PostgreSQL database dump complete
--




-- 初始化发生在业务触发器安装前，防止回填种子意外写入受保护系统表。
-- sf_dict_type: 14 seed rows; only del_flag=0, no development audit identity.
INSERT INTO public.sf_dict_type ("dict_id","menu_id","dict_name","dict_type","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1,144,'工区','work_area','0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'');
INSERT INTO public.sf_dict_type ("dict_id","menu_id","dict_name","dict_type","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (2,144,'见证点','witness_point','0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'');
INSERT INTO public.sf_dict_type ("dict_id","menu_id","dict_name","dict_type","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (3,144,'作业计划工序','plan_process','0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'');
INSERT INTO public.sf_dict_type ("dict_id","menu_id","dict_name","dict_type","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (4,273,'供方见证点','customer_witness_point','0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'');
INSERT INTO public.sf_dict_type ("dict_id","menu_id","dict_name","dict_type","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (5,273,'供方见证工序','customer_witness_process','0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'');
INSERT INTO public.sf_dict_type ("dict_id","menu_id","dict_name","dict_type","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (6,100,'外部公司','external_company','0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'');
INSERT INTO public.sf_dict_type ("dict_id","menu_id","dict_name","dict_type","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (7,106,'外部部门','external_dept','0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'');
INSERT INTO public.sf_dict_type ("dict_id","menu_id","dict_name","dict_type","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (9,154,'监理方','supervisor_party','0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_type ("dict_id","menu_id","dict_name","dict_type","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (10,154,'签订情况','agreement_status','0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'监造协议台账');
INSERT INTO public.sf_dict_type ("dict_id","menu_id","dict_name","dict_type","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (11,154,'见证计划分解情况','sf_decompose_status','0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'监造协议台账');
INSERT INTO public.sf_dict_type ("dict_id","menu_id","dict_name","dict_type","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (12,169,'协议风险状态','sf_agreement_risk_status','0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'监造协议台账');
INSERT INTO public.sf_dict_type ("dict_id","menu_id","dict_name","dict_type","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (13,158,'厂内见证计划依据类型','internal_witness_plan_basis','0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'厂内见证计划新建页计划依据类型');
INSERT INTO public.sf_dict_type ("dict_id","menu_id","dict_name","dict_type","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (14,158,'厂内见证状态','internal_witness_result','0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'厂内见证计划新建页见证状态');
INSERT INTO public.sf_dict_type ("dict_id","menu_id","dict_name","dict_type","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (15,265,'知识文档类型','knowledge_document_type','0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'dict_value使用数字字符串递增；0永久保留为RCA案例');
-- sf_dict_data: 766 seed rows; only del_flag=0, no development audit identity.
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1,1,1,'试装','1',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (2,1,2,'线圈','2',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (3,1,3,'电装','3',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (4,1,4,'电装(试装)','4',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (5,1,5,'金工','5',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (6,1,6,'临港试装','6',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (7,1,7,'临港定子','7',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (8,1,8,'外协','8',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (9,1,9,'服务事业部','9',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (10,6,1,'中国核电工程有限公司','1',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (11,6,2,'中核工程咨询有限公司','2',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (12,6,3,'上海核工程研究设计院股份有限公司','3',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (13,7,1,'监理部','1',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (14,7,2,'质量监督部','2',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (15,7,3,'现场监理组','3',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (16,3,1,'定线端部成型,胶化','1',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (17,3,2,'定线VPI','2',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (18,3,3,'定子电气试验','3',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (19,3,4,'定子结尾','4',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (20,3,5,'定子嵌线','5',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (21,3,6,'定子敲槽锲等','6',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (22,3,7,'定子清理电气试验','7',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (23,3,8,'定子压装','8',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (24,3,9,'定子装焊两端部件','9',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (25,3,10,'定子总装试车','10',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (26,3,11,'转子超速','11',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (27,3,12,'转子出厂校调','12',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (28,3,13,'转子穿轴向引线','13',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (29,3,14,'转子精车','14',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (30,3,15,'转子嵌线 烘压 敲中间槽锲','15',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (31,3,16,'转子嵌线(含敲槽楔,烘压)','16',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (32,3,17,'转子清理,喷漆','17',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (33,3,18,'转子油漆,通风试验','18',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (34,4,1,'水压试验','1',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (35,4,2,'毛刺检查','2',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (36,4,3,'漆膜厚度检查','3',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (37,4,4,'表面绝缘电阻测量','4',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (38,4,5,'尺寸精度检查','5',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (39,4,6,'机座水压试验','6',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (40,4,7,'出厂调试','7',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (41,4,8,'出厂调试试验','8',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (42,4,9,'差压阀特性试验','9',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (43,4,10,'耐压试验','10',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (44,4,11,'泵油压试验及清洁度检查','11',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (45,4,12,'泵水压试验及清洁度检查','12',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (46,4,13,'表面绝缘电阻','13',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (47,4,14,'动平衡试验','14',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (48,4,15,'超速试验','15',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (49,4,16,'气密试验','16',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (50,4,17,'绕组交流耐压试验','17',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (51,4,18,'铁芯尺寸检查','18',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (52,2,1,'交流阻抗的测定','1',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (53,2,2,'关键部位加工尺寸及精度','2',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (54,2,3,'关键部位加工尺寸及精度(出厂校调)','3',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (55,2,4,'动平衡时轴及轴承振动值','4',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (56,2,5,'动平衡时轴振动值','5',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (57,2,6,'动态波形法测转子匝间短路','6',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (58,2,7,'动态波形法测转子匝间绝缘','7',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (59,2,8,'单定子气密试验','8',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (60,2,9,'单根线棒绝缘介质损失角测定','9',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (61,2,10,'单根线棒绝缘介质角测定','10',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (62,2,11,'单根线棒耐压检查,电晕试验','11',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (63,2,12,'定子内部清洁度检查','12',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (64,2,13,'定子水冷总进出水管绝缘电阻','13',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (65,2,14,'定子线圈端部固有频率试验','14',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (66,2,15,'定子绕组出厂前水压试验','15',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (67,2,16,'定子绕组手包绝缘电位外移试验','16',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (68,2,17,'定子绕组气密试验','17',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (69,2,18,'定子绕组水压试验','18',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (70,2,19,'定子绕组水流量试验','19',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (71,2,20,'定子绕组热水流试验','20',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (72,2,21,'定子绕组端部模态的测定','21',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (73,2,22,'定子绕组耐水压试验','22',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (74,2,23,'总进出水管绝缘电阻测定','23',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (75,2,24,'整机气密试验(不含转子)','24',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (76,2,25,'槽楔装配检查','25',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (77,2,26,'槽衬装配质量检查','26',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (78,2,27,'槽衬(槽绝缘)耐压试验','27',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (79,2,28,'测温元件埋设检查','28',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (80,2,29,'测温元件直流电阻及绝缘电阻测定','29',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (81,2,30,'端盖水压试验','30',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (82,2,31,'线棒尺寸,绝缘检查','31',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (83,2,32,'线棒焊接质量检查','32',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (84,2,33,'绕组下线及焊接检查','33',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (85,2,34,'绕组交流耐压试验','34',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (86,2,35,'绕组交流耐压试验(出厂前)','35',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (87,2,36,'绕组冷态直流电阻测定','36',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (88,2,37,'绕组冷态直流电阻测定(出厂前)','37',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (89,2,38,'绕组冷态直流电阻(出厂前)','38',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (90,2,39,'绕组工频耐压试验(出厂前)','39',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (91,2,40,'绕组气密试验','40',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (92,2,41,'绕组水流量试验','41',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (93,2,42,'绕组直流耐压及直流泄漏测定','42',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (94,2,43,'绕组直流耐压泄漏电流','43',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (95,2,44,'绕组绝缘电阻测定','44',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (96,2,45,'绕组绝缘电阻测量(出厂前)','45',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (97,2,46,'绕组绝缘电阻(出厂前)','46',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (98,2,47,'绝缘水管装配及连接','47',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (99,2,48,'超速试验','48',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (100,2,49,'超速试验(滑环轴和发电机转子连接一起进行动平衡和超速试验','49',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (101,2,50,'转子交流阻抗测试','50',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (102,2,51,'转子引线出厂气密试验','51',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (103,2,52,'转子引线气密试验','52',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (104,2,53,'转子绕组下线及焊接检查(含槽楔装配后耐压)','53',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (105,2,54,'转子超速试验','54',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (106,2,55,'转子轴系动平衡试验','55',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (107,2,56,'转子通风孔插片检查','56',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (108,2,57,'转子通风孔检查','57',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (109,2,58,'转子通风流量试验','58',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (110,2,59,'转子通风试验','59',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (111,2,60,'轴承出油和轴瓦温度','60',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (112,2,61,'轴承对地绝缘电阻','61',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (113,2,62,'铁芯尺寸及形状检查','62',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (114,2,63,'铁芯尺寸检查','63',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (115,2,64,'铁芯损耗发热试验 (压装后)','64',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (116,2,65,'铁芯损耗发热试验(压装后)','65',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (128,9,1,'CNPEC监理','0',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (129,10,1,'监造协议已签订','0',NULL,'success',1,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (130,10,2,'监造协议待签订','1',NULL,'warning',0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (131,10,3,'监造协议洽谈中','2',NULL,'warning',0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (132,10,4,'无监造','3',NULL,'default',0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (133,10,5,'核电MQCP','4',NULL,'processing',0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (134,10,6,'项目MPP,由服务事业部负责','5',NULL,'processing',0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (135,10,7,'预投工号,事业部负责','6',NULL,'processing',0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (136,9,2,'电能北京','1',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (137,9,3,'西安热工院','2',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (138,9,4,'国家能源','3',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (139,9,5,'中核监理','4',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (140,9,6,'中煤工程咨询监理','5',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (141,9,7,'北京中唐电监理','6',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (142,9,8,'北京华电万方','7',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (143,9,9,'北京华电监理','8',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (144,11,1,'未分解','0',NULL,'default',1,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (145,11,2,'部分分解','1',NULL,'warning',0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (146,11,3,'已分解','2',NULL,'success',0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'原型图预置');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (147,12,1,'监造协议待签订','1',NULL,'warning',0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'风险状态');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (148,12,2,'监造协议洽谈中','2',NULL,'warning',0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'风险状态');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (149,13,10,'监造协议','10',NULL,NULL,0,'1','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'plan_basis改用agreement_status数字编码,旧文本值停用');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (150,13,8,'ITP','8',NULL,NULL,0,'1','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'plan_basis改用agreement_status数字编码,旧文本值停用');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (151,13,12,'质量计划','12',NULL,NULL,0,'1','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'plan_basis改用agreement_status数字编码,旧文本值停用');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (152,13,9,'无','9',NULL,NULL,0,'1','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'plan_basis改用agreement_status数字编码,旧文本值停用');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (153,13,11,'试行','11',NULL,NULL,0,'1','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'plan_basis改用agreement_status数字编码,旧文本值停用');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (154,14,1,'一次通过','1',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'厂内见证状态');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (155,14,2,'非一次通过','2',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'厂内见证状态');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (158,3,19,'出厂校调,气密,通风试验,出厂试验,装箱发运','19',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (159,3,20,'定子上层嵌线','20',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (160,3,21,'定子上层烘焙','21',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (161,3,22,'定子下层嵌线','22',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (162,3,23,'定子下层嵌线,压杆绑扎,端部填塞,绑扎,下层耐压','23',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (163,3,24,'定子下层烘焙','24',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (164,3,25,'定子主工位铁心环吊装,加压,及收紧支持筋','25',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (165,3,26,'定子嵌线前准备,装锥环','26',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (166,3,27,'定子总烘,喷漆','27',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (167,3,28,'定子敲槽锲 接头下嵌线台','28',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (168,3,29,'定子清理 接小元件','29',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (169,3,30,'定子焊挡风环等','30',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (170,3,31,'定子装屏蔽环等','31',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (171,3,32,'定子装筋','32',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (172,3,33,'定子装管子,包绝缘(含散发)','33',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (173,3,34,'定子铁心端部叠装','34',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (174,3,35,'定子铁心翻身及清理','35',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (175,3,36,'定线包扎','36',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (176,3,37,'定线焊接','37',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (177,3,38,'定线直线胶化','38',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (178,3,39,'定线落料,拼编换','39',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (179,3,40,'嵌线,试验','40',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (180,3,41,'拆除线圈,导电螺杆','41',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (181,3,42,'拆风扇座,汽励端大护环','42',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (182,3,43,'敲出槽楔,拆端部垫块','43',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (183,3,44,'机座内环油漆','44',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (184,3,45,'机座加工(外协)','45',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (185,3,46,'烘压,冷却,试验','46',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (186,3,47,'热套大护环,风扇及相关试验','47',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (187,3,48,'线圈返修','48',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (188,3,49,'转子偏心孔','49',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (189,3,50,'转子动平衡,超速','50',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (190,3,51,'转子去毛','51',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (191,3,52,'转子护环退漆,进厂校调,拆风叶','52',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (192,3,53,'转子整套(含烘焙)','53',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (193,3,54,'转子清理,拆平衡螺丝','54',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (194,3,55,'转子车止口','55',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (195,3,56,'转子配镄','56',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (196,3,57,'转子钻铰','57',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (197,3,58,'转子铣槽分包','58',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (198,3,59,'转线包扎','59',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (199,3,60,'转线焊接','60',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (200,3,61,'转线绕线','61',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (201,3,62,'转线退火','62',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (202,3,63,'配楔下垫条,敲槽楔,试验','63',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (203,3,64,'配端部垫块,上车车止口,包护环绝缘,试验','64',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (204,3,65,'铁心环机械手叠装','65',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (221,2,66,'出厂校调,气密,通风试验,出厂试验,装箱发运','66',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (222,2,67,'定子上层嵌线','67',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (223,2,68,'定子上层烘焙','68',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (224,2,69,'定子下层嵌线','69',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (225,2,70,'定子下层嵌线,压杆绑扎,端部填塞,绑扎,下层耐压','70',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (226,2,71,'定子下层烘焙','71',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (227,2,72,'定子主工位铁心环吊装,加压,及收紧支持筋','72',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (228,2,73,'定子压装','73',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (229,2,74,'定子嵌线前准备,装锥环','74',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (230,2,75,'定子总烘,喷漆','75',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (231,2,76,'定子敲槽锲 接头下嵌线台','76',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (232,2,77,'定子清理 接小元件','77',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (233,2,78,'定子焊挡风环等','78',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (234,2,79,'定子电气试验','79',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (235,2,80,'定子结尾','80',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (236,2,81,'定子装屏蔽环等','81',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (237,2,82,'定子装筋','82',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (238,2,83,'定子装管子,包绝缘(含散发)','83',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (239,2,84,'定子铁心端部叠装','84',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (240,2,85,'定子铁心翻身及清理','85',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (241,2,86,'定线包扎','86',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (242,2,87,'定线焊接','87',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (243,2,88,'定线直线胶化','88',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (244,2,89,'定线端部成型,胶化','89',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (245,2,90,'定线落料,拼编换','90',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (246,2,91,'嵌线,试验','91',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (247,2,92,'拆除线圈,导电螺杆','92',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (248,2,93,'拆风扇座,汽励端大护环','93',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (249,2,94,'敲出槽楔,拆端部垫块','94',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (250,2,95,'机座内环油漆','95',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (251,2,96,'机座加工(外协)','96',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (252,2,97,'烘压,冷却,试验','97',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (253,2,98,'热套大护环,风扇及相关试验','98',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (254,2,99,'线圈返修','99',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (255,2,100,'转子偏心孔','100',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (256,2,101,'转子动平衡,超速','101',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (257,2,102,'转子去毛','102',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (258,2,103,'转子嵌线(含敲槽楔,烘压)','103',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (259,2,104,'转子护环退漆,进厂校调,拆风叶','104',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (260,2,105,'转子整套(含烘焙)','105',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (261,2,106,'转子清理,喷漆','106',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (262,2,107,'转子清理,拆平衡螺丝','107',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (263,2,108,'转子车止口','108',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (264,2,109,'转子配镄','109',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (265,2,110,'转子钻铰','110',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (266,2,111,'转子铣槽分包','111',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (267,2,112,'转线包扎','112',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (268,2,113,'转线焊接','113',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (269,2,114,'转线绕线','114',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (270,2,115,'转线退火','115',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (271,2,116,'配楔下垫条,敲槽楔,试验','116',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (272,2,117,'配端部垫块,上车车止口,包护环绝缘,试验','117',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (273,2,118,'铁心环机械手叠装','118',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'wpt-template-import-20260724');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (291,13,1,'监造协议已签订','0',NULL,'success',0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'厂内见证计划依据类型');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (292,13,2,'监造协议待签订','1',NULL,'warning',0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'厂内见证计划依据类型');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (293,13,3,'监造协议洽谈中','2',NULL,'warning',0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'厂内见证计划依据类型');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (294,13,4,'无监造','3',NULL,'default',0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'厂内见证计划依据类型');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (295,13,5,'核电MQCP','4',NULL,'processing',0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'厂内见证计划依据类型');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (296,13,6,'项目MPP,由服务事业部负责','5',NULL,'processing',0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'厂内见证计划依据类型');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (297,13,7,'预投工号,事业部负责','6',NULL,'processing',0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'厂内见证计划依据类型');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (386,15,0,'意见整改单案例','0',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'RCA案例仅关联已关闭且流程完成的RCA');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (387,15,1,'技术文件','1',NULL,NULL,1,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (388,15,2,'法规标准','2',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (389,15,3,'经验反馈','3',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (390,15,4,'培训资料','4',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (392,3,66,'铣接头','66',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (393,3,67,'喷砂','67',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (394,3,68,'绝缘处理及车绝缘档外圆尺寸','68',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (395,3,69,'地绝缘试验','69',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (396,3,70,'准备及装配','70',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (397,3,71,'电阻焊:','71',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (398,3,72,'焊','72',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (399,3,73,'车:车割试环及应力环','73',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (400,3,74,'车:粗,精车(须确认理化试验结果)','74',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (401,3,75,'热套准备,烘房预热,装配中心环与护环,预装,划线,钻,攻I视图底孔与螺孔','75',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (402,3,76,'镗:按需修配','76',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (403,3,77,'钳:去毛,清理','77',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (404,3,78,'序001和序002中频焊接及弯圆弧','78',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (405,3,79,'锯头:锯正二端头','79',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (406,3,80,'落料,敲编号,铣舌榫接头','80',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (407,3,81,'划线,铣孔','81',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (408,3,82,'冲制','82',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (409,3,83,'电阻焊','83',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (410,3,84,'装配J引线处的导电螺杆','84',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (411,3,85,'清理后烘焙','85',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (412,3,86,'电镀','86',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (413,3,87,'包扎','87',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (414,3,88,'铭牌装配','88',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (415,3,89,'手工乌极氩弧焊','89',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (416,3,90,'装:按图要求装配.','90',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (417,3,91,'焊接','91',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (418,3,92,'焊接:按图示位置装配焊接序2','92',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (419,3,93,'焊接部位清理后补刷清漆保护','93',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (420,3,94,'装配序1引接线','94',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (421,3,95,'零件车加工','95',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (422,3,96,'激光刻字','96',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (423,3,97,'焊:按图要求氩弧焊','97',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (424,3,98,'焊缝着色检查','98',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (425,3,99,'安装垫圈,包绝缘,水压试验','99',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (426,3,100,'装螺纹衬套及焊接头及塞子','100',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (427,3,101,'超声波探伤,气密水压试验','101',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (428,3,102,'电镀:按图示要求镀银.','102',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (429,3,103,'装螺纹衬套','103',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (430,3,104,'钳:配装焊项43,44,45,46','104',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (431,3,105,'钳:攻螺孔,去毛,清理','105',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (432,3,106,'油漆,防锈:','106',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (433,3,107,'卷包,烘压,拆脱模材料','107',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (434,3,108,'氩弧焊','108',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (435,3,109,'焊    按图纸要求项1项2进行氩弧焊','109',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (436,3,110,'钳    按要求进行泵水压检查焊缝','110',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-作业计划工序-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (455,1,10,'线圈工区','10',NULL,NULL,0,'1','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-工区-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (456,1,11,'试装工区','11',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-工区-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (457,1,12,'电装工区','12',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-工区-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (458,1,13,'金工工区','13',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-工区-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (459,1,14,'外协处','14',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-工区-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (460,1,15,'供应处','15',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-工区-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (461,1,16,'质控部','16',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'批量导入-工区-20260828');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (462,5,1,'定线','1',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (463,5,2,'定线VPI','2',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (464,3,111,'完工文件(质量篇)审查','111',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'nqp-wpt-backfill-B0300H30J043-20260909');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (465,3,112,'开工先决条件检查','112',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'nqp-wpt-backfill-B0300H30J043-20260909');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (466,3,113,'开工先决条件检查2','113',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'nqp-wpt-backfill-B0300H30J043-20260909');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (467,3,114,'开工先决条件检查3','114',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'nqp-wpt-backfill-B0300H30J043-20260909');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (468,3,115,'质量计划关闭','115',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'nqp-wpt-backfill-B0300H30J043-20260909');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (471,2,119,'完工文件(质量篇)审查','119',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'nqp-wpt-backfill-B0300H30J043-20260909');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (472,2,120,'开工先决条件检查','120',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'nqp-wpt-backfill-B0300H30J043-20260909');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (473,2,121,'开工先决条件检查2','121',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'nqp-wpt-backfill-B0300H30J043-20260909');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (474,2,122,'开工先决条件检查3','122',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'nqp-wpt-backfill-B0300H30J043-20260909');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (475,2,123,'质量计划关闭','123',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'nqp-wpt-backfill-B0300H30J043-20260909');
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (565,3,116,'机座与铁心穿装调整','116',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (566,3,117,'机座与铁心穿装焊接','117',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (567,1,17,'线圈工区','17',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (568,15,5,'培训2','5',NULL,NULL,0,'1','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (671,1,18,'临港定子(临港试装)','18',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (672,15,7,'导入验收_20261020_01','6',NULL,NULL,0,'1','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (673,15,8,'导入验收_20261020_02','7',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (674,15,9,'导入验收_20261020_03','8',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (675,15,10,'导入验收_20261020_04','9',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (676,3,118,'机座油漆','118',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (677,1,19,'临港','19',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (678,3,119,'定子焊环笼','119',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (679,3,120,'机座铁心穿装调整','120',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (680,3,121,'机座铁心穿装焊接','121',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (681,3,122,'定子嵌线准备','122',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (682,3,123,'定子烘焙','123',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (683,3,124,'转子装箱','124',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (684,3,125,'机座焊弹簧板','125',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (685,3,126,'机座焊挡风板','126',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (686,3,127,'定子端部叠片至铁心吊出压装工位','127',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (687,10,8,'验收签订_20261022_2128','7',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (688,9,10,'验收监理方_20261022_2128','9',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (689,10,9,'验收签订_20261022_2135','8',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (690,9,11,'验收监理方_20261022_2135','10',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (691,10,10,'验收签订_20261022_2145','9',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (692,9,12,'验收监理方_20261022_2145','11',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (693,1,20,'001','20',NULL,'default',0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (695,3,128,'机座装加热器等(QD)','128',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (696,1,21,'QD','21',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (697,3,129,'定子嵌线(QD)','129',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (698,3,130,'定子整浸(QD)','130',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (699,3,131,'定子GVPI后处理等(QD)','131',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (700,3,132,'定子穿装焊接(QD)','132',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (701,3,133,'定子总装(QD)','133',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (702,3,134,'定子结尾(整机)(QD)','134',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (703,3,135,'定子线圈(外包QD)','135',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (704,3,136,'定子压装(QD)','136',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (705,3,137,'定子结尾(QD)','137',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (706,3,138,'定子总装','138',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (707,3,139,'转子镗端面孔','139',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (708,3,140,'转子钻,铰安全销孔等','140',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (709,3,141,'转子装圆锥销,去毛清理,装隔环等','141',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (710,3,142,'转子出厂镗孔','142',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (711,1,22,'物流','22',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (712,1,23,'/','23',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (713,3,143,'机座去毛,清理及预装挡风板','143',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (714,3,144,'机座密封条装配','144',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (715,3,145,'定子上层嵌线,敲槽楔等','145',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (716,3,146,'定子铜排焊接','146',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (717,3,147,'定子层间压板安装等及包鼻端绝缘','147',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (718,3,148,'GVPI前处理','148',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (719,3,149,'定子整浸','149',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (720,3,150,'GVPI后处理','150',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (721,3,151,'弹簧板支架装配,焊接','151',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (722,3,152,'定子安装挡风板等','152',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (723,3,153,'转子嵌线(含烘压,敲槽楔)','153',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (724,3,154,'转子整套(电装)','154',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (725,3,155,'转子整套(金工)','155',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (726,3,156,'机座金加工(外协)','156',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (727,3,157,'机座清理(外协)','157',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (728,3,158,'机座预装总水管','158',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (729,3,159,'机座装挡风板','159',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (730,3,160,'机座油漆及保护','160',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (731,3,161,'机座安装压圈挡风板','161',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (732,3,162,'定子装锥环,嵌线','162',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (733,3,163,'内定子弹簧板支架焊接等','163',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (734,3,164,'定子铁心穿装','164',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (735,3,165,'定子铁心弹簧板焊接等','165',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (736,3,166,'总水管和绝缘引水管安装等','166',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (737,3,167,'定子总烘','167',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (738,3,168,'转子车止口1','168',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (739,3,169,'转子敲阻尼槽锲 配木块','169',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (740,3,170,'转子车止口2','170',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (741,3,171,'转子钻铰销孔','171',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (742,3,172,'转子装隔环等','172',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (743,3,173,'转线冲孔','173',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (744,3,174,'转线第二次刷清,校直,精落','174',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (745,3,175,'转线铣床加工','175',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (746,3,176,'转线刷清,抛光','176',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (747,3,177,'转线烘压,校短路','177',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (748,3,178,'转线开孔','178',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (749,3,179,'转线焊接,贴绝缘','179',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (750,3,180,'转线包防护带','180',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (751,3,181,'转子粗精车分包','181',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (752,3,182,'定线弯角成型','182',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (753,3,183,'定线胶化','183',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (754,3,184,'定线模压','184',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (755,3,185,'转线刷清,落料,校直','185',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (756,3,186,'转子水箱鏕管','186',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (757,3,187,'转子套小护环等','187',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (758,3,188,'转子车辐轮','188',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (759,3,189,'转子钻平衡孔','189',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (760,3,190,'转子出厂油漆','190',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (761,3,191,'转子出厂试验','191',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (762,3,192,'转子铣槽(包含月亮槽)','192',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (763,3,193,'转子镗床扩槽(包含偏心孔)','193',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (764,3,194,'定子解体','194',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (765,3,195,'定子出线装配','195',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (766,3,196,'机座金加工(巨能)','196',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (767,3,197,'机座相关部件装配','197',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (768,3,198,'连接铜排焊接,包鼻端绝缘','198',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (769,3,199,'定子总烘,内圆油漆等','199',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (770,3,200,'定子电气试验等','200',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (771,3,201,'定子焊接弹簧板支架及油漆','201',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (772,3,202,'机座铁心安装调整','202',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (773,3,203,'下机座与内定子焊接','203',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (774,3,204,'转子去毛,装盘车齿轮等','204',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (775,3,205,'转子油漆','205',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (776,3,206,'定子槽楔装配,绑扎灌胶','206',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (777,3,207,'转子扩槽','207',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (778,3,208,'转子嵌线(含烘压,敲槽楔,配木块)','208',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (779,3,209,'转线贴直线绝缘','209',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (780,3,210,'转线贴绝缘','210',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (781,3,211,'转线清理','211',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (782,3,212,'定子铁心第二次热压完成','212',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (783,3,213,'定子铁心再收紧及检测,夹紧环装配等,吊出工位','213',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (784,3,214,'定子铁心夹紧环焊接等','214',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (785,3,215,'定子铁心翻身,总烘,铁耗试验等','215',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (786,3,216,'转子粗精车','216',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (787,3,217,'转线智能线加工','217',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (788,3,218,'转线去毛,校直等','218',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (789,3,219,'转子铣扩槽(英格索半扩)','219',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (790,3,220,'机座金加工','220',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (791,3,221,'机座清理','221',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (792,3,222,'转子半扩槽转镗床','222',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (793,3,223,'转子部分铣槽','223',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (794,3,224,'定线端部成型','224',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (795,3,225,'定线端部胶化','225',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (796,3,226,'机座总进出水管装配','226',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (797,3,227,'机座清理,油漆','227',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (798,3,228,'机座密封板装配','228',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (799,3,229,'内定子穿装','229',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (800,3,230,'内定子穿装焊接等','230',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (801,3,231,'机座预装冷却器挡风板','231',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (802,3,232,'定子主引线安装','232',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (803,3,233,'定子绝缘盒,引水管安装','233',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (804,3,234,'转子镗端面孔(含铣镗引线)','234',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (805,3,235,'转子配钻,装隔环','235',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (806,3,236,'转子钻径向孔','236',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (807,3,237,'转子装动叶片','237',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (808,3,238,'转子车动风叶,出厂校调','238',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (809,3,239,'转子通风试验','239',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (810,3,240,'转线去毛,校直,焊挡块','240',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (811,3,241,'转线烘压','241',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (812,3,242,'转子拆线圈等','242',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (813,3,243,'转子重新嵌线(含敲槽楔,烘压)','243',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (814,3,244,'转子重新整套(含烘焙)等','244',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (815,3,245,'定子铁心穿装调整及焊接保护','245',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (816,3,246,'定子凸环配车及焊接','246',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (817,3,247,'定子总水管及绝缘引水管安装','247',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (818,3,248,'定子喷漆','248',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (819,3,249,'转子车水箱外圆等','249',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (820,3,250,'机座弹簧板安装,焊接','250',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (821,3,251,'机座油漆,防锈','251',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (822,3,252,'上下机座安装密封条','252',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (823,3,253,'定子铁心检查清理,铁耗等','253',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (824,3,254,'机座金加工,清理(盛重)','254',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (825,3,255,'机座预装总水管,焊接穿线管等','255',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (826,3,256,'机座配钻螺孔,划,焊接地板,清理等','256',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (827,3,257,'定子主工位铁心环吊装,加压','257',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (828,3,258,'定子收支持筋,装环笼及保护','258',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (829,3,259,'定子铁心环笼焊接','259',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (830,3,260,'定子端部磁屏蔽2端叠装及烘压','260',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (831,3,261,'定线复形','261',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (832,3,262,'定子型式试验','262',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (833,3,263,'转子出厂吹水,总泵,出厂试验','263',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (834,3,264,'机座金加工(加工中心全做)','264',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (835,3,265,'机座立式清理','265',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (836,3,266,'机座焊风区隔板','266',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (837,3,267,'转线铣鱼尾','267',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (838,3,268,'转线数铣通风孔','268',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (839,3,269,'转线铣长槽斜孔','269',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (840,3,270,'转线刷清喷砂','270',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (841,3,271,'转线烘压清余胶','271',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (842,3,272,'转子镗辐轮孔','272',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (843,3,273,'定子收铁心配装挡风板','273',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (844,3,274,'转子1/3扩槽转镗床','274',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (845,3,275,'转子敲阻尼 配木块','275',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (846,3,276,'定子内环油漆','276',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (847,3,277,'磁屏蔽叠装','277',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (848,3,278,'转子铣,1/3扩槽(英格索)','278',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (849,3,279,'转子粗精车1','279',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (850,3,280,'转子粗精车2','280',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (851,3,281,'转子铣槽,扩槽','281',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (852,3,282,'转子钻外圆孔','282',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (853,3,283,'转子装动风叶','283',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (854,3,284,'转子车动风叶','284',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (855,3,285,'转子去毛,装隔环','285',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (856,3,286,'转子装导电杆','286',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (857,3,287,'转子防锈','287',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (858,3,288,'集电环轴外协超速','288',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (859,3,289,'转子整体敲槽锲,配木块','289',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (860,3,290,'定子铁心2.6m热压完成','290',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (861,3,291,'定子铁心6.5m冷压完成','291',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (862,3,292,'转线倒角清理','292',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (863,3,293,'转线校直抛光','293',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (864,3,294,'转线内窥镜检查','294',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (865,3,295,'转线铆塞棒','295',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (866,3,296,'转线烘压,开孔','296',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (867,3,297,'机座金加工(260镗床全做)','297',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (868,3,298,'机座焊铰链,半圆钢等','298',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (869,3,299,'机座补漆','299',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (870,3,300,'转线落料,敲编号','300',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (871,3,301,'转线铣槽','301',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (872,3,302,'转子镗床加工胶木槽,平衡孔','302',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (873,3,303,'转子铣扩槽','303',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (874,3,304,'转子嵌线,烘压,敲槽锲','304',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (875,3,305,'转线烘压,开孔,校短路','305',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (876,3,306,'转线端部加工','306',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (877,3,307,'转线端部贴绝缘,包防护带','307',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (878,3,308,'励磁机耐压,结尾,油漆返修等','308',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (879,3,309,'励磁机总装试车','309',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (880,3,310,'励磁机钻销孔,复装油漆等','310',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (881,3,311,'励磁机接线,装整流盘风罩,焊接定位块等','311',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (882,3,312,'机座金加工(加工中心)','312',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (883,3,313,'机座就位,焊接,打磨等','313',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (884,3,314,'机座盖板装配及防锈','314',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (885,3,315,'预装励端总水管','315',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (886,3,316,'定子铁心磁屏蔽及端部叠装及烘压','316',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (887,3,317,'定子铁心第一次热压完成','317',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (888,3,318,'转子划线,装环','318',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (889,3,319,'转子钻孔,攻螺纹','319',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (890,3,320,'电枢线圈','320',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (891,3,321,'转线刷清','321',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (892,3,322,'转线校直,落料','322',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (893,3,323,'转线铣孔','323',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (894,3,324,'转线铣小孔,倒角','324',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (895,3,325,'转线喷砂,抛光','325',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (896,3,326,'(外协)主励磁机定子机座焊接加工','326',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (897,3,327,'励磁机装弧键,拆压具,去毛,清理','327',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (898,3,328,'励磁机电枢嵌线','328',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (899,3,329,'励磁机拆转轴钢丝箍,清理检查','329',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (900,3,330,'励磁机车转轴绝缘','330',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (901,3,331,'励磁机开键槽,清理,划线,配键','331',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (902,3,332,'定子整浸包装','332',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (903,3,333,'外协整浸(巨峰)','333',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (904,3,334,'转子配镄分包','334',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (905,3,335,'转子车止口分包','335',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (906,3,336,'转子铣键槽分包','336',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (907,1,24,'先锋','24',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (908,3,337,'转子嵌线','337',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (909,3,338,'转子热套中心环','338',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (910,3,339,'转子车中心环','339',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (911,3,340,'转子装环键,钻孔','340',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (912,3,341,'转子风扇装配','341',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (913,3,342,'转子配键','342',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (914,3,343,'转子装配轴向,径向引线','343',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (915,3,344,'转子对接集电环或励磁机等','344',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (916,3,345,'定子钻筋(外协)','345',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (917,3,346,'定子装筋(外协)','346',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (918,3,347,'转子龙门铣扩槽','347',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (919,3,348,'转子后续装配等','348',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (920,3,349,'转线外协','349',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (921,3,350,'转子外协龙门铣扩槽','350',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (922,3,351,'转子外协外协龙门铣扩槽','351',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (923,3,352,'NCR10872处理','352',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (924,3,353,'转子装齿轮,去毛等','353',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (925,3,354,'转子运输启东','354',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (926,3,355,'按<中设计26-0957>定子等部件重新喷漆','355',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (927,3,356,'转子拆联轴器','356',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (928,3,357,'转子车联轴器档','357',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (929,3,358,'转子铣汽端键槽','358',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (930,3,359,'转子套联轴器','359',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (931,3,360,'转子校调联轴器','360',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (932,3,361,'定子端部叠装','361',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (933,3,362,'定子铁心环吊装,加压及调整支持筋','362',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (934,3,363,'定子装夹紧环','363',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (935,3,364,'定子铁耗及清理','364',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (936,3,365,'定线端部成形,胶化','365',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (937,3,366,'转子去毛,装测速齿轮等','366',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (938,3,367,'转子外协配镄','367',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (939,3,368,'转子外协车止口','368',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (940,3,369,'转子镗床扩槽','369',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (941,3,370,'转子外协镗床扩槽','370',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (942,3,371,'转子半扩槽转框架','371',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (943,3,372,'转线直线外购','372',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (944,3,373,'机座与铁心穿装,焊接','373',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (945,3,374,'定子铁耗与出线装配','374',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (946,3,375,'机座装加热器及密封条等','375',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (947,3,376,'定子GVPI前处理','376',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (948,3,377,'定子GVPI浸渍,烘焙','377',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (949,3,378,'定子GVPI后处理及铁心装密封条','378',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (950,3,379,'定子耳板与夹紧环焊接','379',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (951,3,380,'转子整套','380',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (952,3,381,'转子装风叶等','381',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (953,3,382,'转子清理,去毛等','382',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (954,3,383,'定子GVPI前处理等','383',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (955,3,384,'出GVPI浸渍后冷却','384',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (956,3,385,'转子去毛等','385',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (957,3,386,'定子端部叠装及烘压等','386',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (958,3,387,'定子主工位铁心环吊装,加压及调整支持筋','387',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (959,3,388,'转子铣,半扩槽(英格索)','388',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (960,3,389,'转线去毛,校直','389',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (961,3,390,'定子槽楔装配,绑扎','390',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (962,3,391,'定子总烘,内圆,绕组端部油漆','391',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (963,3,392,'车联轴器','392',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (964,3,393,'清理','393',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (965,3,394,'轴系平衡开车','394',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (966,3,395,'整流盘及导风罩安装调整(6)','395',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (967,3,396,'接地碳刷安装调试','396',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (968,3,397,'安装冷却器','397',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (969,3,398,'冷却器管路安装','398',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (970,3,399,'开车前试验检查(8)','399',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (971,3,400,'安装本体隔音外罩','400',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (972,3,401,'开车试验(9,10)','401',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (973,3,402,'励磁机出厂电气试验(11)','402',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (974,3,403,'解体,下平台','403',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (975,3,404,'拆隔音外罩,拆拖动电机和试验滑环','404',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (976,3,405,'试验完成后解体检查','405',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (977,3,406,'盘车齿轮与油挡装配','406',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (978,3,407,'部件恢复','407',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (979,3,408,'励磁机装箱(12,13)','408',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (980,3,409,'励磁机超速','409',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (981,3,410,'励磁机热套电枢','410',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (982,3,411,'励磁机配装2根键','411',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (983,3,412,'励磁机试耐压','412',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (984,3,413,'励磁机电枢连接线与交流引线焊接,试验,松穿心螺杆螺栓,焊接','413',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (985,3,414,'励磁机拆钢丝箍,清理,安装打箍工装,励磁机打无纬带箍及整流盘无纬带及烘焙,冷却,轴向引线单件拼装','414',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (986,3,415,'励磁机配车电枢平衡环(出平衡环配加工流程,平衡环加工)','415',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (987,3,416,'励磁机装电枢平衡环等,轴向引线安装','416',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (988,3,417,'励磁机装风扇,励磁机热套副励磁机转子','417',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (989,3,418,'励磁机装整流组件等,试验','418',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (990,3,419,'安装磁钢','419',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (991,3,420,'励磁机校调风扇外圆','420',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (992,3,421,'励磁机热套绝缘筒','421',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (993,3,422,'励磁机配车绝缘筒外圆','422',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (994,3,423,'励磁机热套测量滑环等','423',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (995,3,424,'励磁机车滑环','424',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (996,3,425,'励磁机装测量引线等','425',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (997,3,426,'励磁机超速(提前一天翻工位)','426',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (998,3,427,'励磁机出厂校调,出厂油漆','427',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (999,3,428,'励磁机装箱发运','428',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1000,3,429,'感应线圈采购','429',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1001,3,430,'轴向引线加工','430',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1002,3,431,'轴向引线安装','431',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1003,3,432,'热套内侧绝缘筒','432',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1004,3,433,'车内侧筒外圆','433',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1005,3,434,'热套集电环,风扇座,及外侧绝缘筒','434',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1006,3,435,'车外侧绝缘筒','435',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1007,3,436,'热套外侧集电环','436',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1008,3,437,'上车加工集电环滑环外圆','437',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1009,3,438,'装集电环导电螺杆','438',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1010,3,439,'转子动平衡,热运转,超速','439',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1011,3,440,'槽绝缘检查','440',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1012,3,441,'通风,气密,出厂试验','441',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1013,3,442,'出厂校调','442',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1014,3,443,'包装,装箱','443',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1015,3,444,'定子结尾(整机)','444',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1016,3,445,'敲槽锲,装端部垫块,包护环绝缘','445',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1017,3,446,'转子热运转,超速,动平衡','446',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1018,3,447,'新线棒单根电气试验','447',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1019,3,448,'回装4根上层线棒,敲槽锲,电气试验','448',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1020,3,449,'装连接压板,电压降试验,配垫块等','449',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1021,3,450,'整机交流耐压试验,上层端部灌胶','450',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1022,3,451,'装上层压板,挡风环,装绝缘盒引水管,电气试验','451',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1023,3,452,'膛内喷漆','452',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1024,3,453,'定子总装,结尾,补漆','453',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1025,3,454,'转子超速,油漆','454',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1026,3,455,'转子气密,通风,出厂试验,出厂校调,包装发运至临港','455',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1027,3,456,'线圈材料采购','456',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1028,3,457,'落料拼编换','457',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1029,3,458,'定线刷覆盖漆等,包装发运至临港','458',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1030,3,459,'安装螺纹套并加工接线杆孔','459',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1031,3,460,'车补焊处,出厂校调','460',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1032,3,461,'转子气密,通风,出厂试验,出厂校调,包装发运','461',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1033,3,462,'热套大护环,风扇及相关试验,装叶片','462',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1034,1,25,'服务','25',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1035,3,463,'转子驳运返厂,出厂校调','463',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1036,3,464,'转子动平衡,超速,油漆','464',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1037,3,465,'气密,通风试验,出厂试验,装箱发运','465',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1038,3,466,'热套大护环,风扇座等,油漆','466',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1039,3,467,'车补焊处,出厂校调,装叶片,发临港','467',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1040,3,468,'气密,通风,出厂试验,装箱发运','468',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1041,3,469,'励磁机转子和永磁机定子开箱和外观检查','469',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1042,3,470,'转子电枢清理检查','470',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1043,3,471,'穿心螺杆检查','471',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1044,3,472,'目视检查电枢连接','472',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1045,3,473,'拆除绑带对Ω引线进行着色探伤','473',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1046,3,474,'励磁机转子复装','474',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1047,3,475,'装箱发运','475',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1048,3,476,'清理副励磁机定子铁心及线圈','476',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1049,3,477,'永磁机定子线圈等表观检查','477',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1050,3,478,'副励磁机定子磕碰位置就行修复','478',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1051,3,479,'测量永磁机定子相电阻,补绝缘漆','479',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1052,3,480,'配端部垫块,包护环绝缘,试验','480',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1053,3,481,'热套大护环,风扇及相关试验,','481',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1054,3,482,'驳运返厂,出厂校调','482',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1055,3,483,'嵌线工装布置','483',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1056,1,26,'采购','26',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1057,3,484,'匝间绝缘采购','484',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1058,1,27,'供应','27',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1059,3,485,'槽底垫条采购','485',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1060,3,486,'槽绝缘采购','486',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1061,3,487,'锲下垫条采购','487',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1062,3,488,'端部垫块采购','488',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1063,3,489,'阻尼槽锲配鐨','489',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1064,3,490,'阻尼槽锲镀银','490',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1065,3,491,'安装阻尼槽锲,更换弹簧板,装端部垫块,包护环绝缘,试验','491',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1066,3,492,'返厂转子开箱,转子全轴表面检查,试验','492',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1067,1,28,'质控','28',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1068,3,493,'转子护环退漆,拆风叶','493',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1069,3,494,'配楔下垫条,敲槽楔,更换阻尼槽锲,试验','494',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1070,3,495,'出厂校调,通风,气密,出厂试验,装箱发运','495',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1071,3,496,'返厂转子开箱,转子全轴表面检查,试验,转子护环退漆,拆风叶','496',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1072,3,497,'拆风扇座,汽励端大护环,敲出槽楔,拆端部垫块','497',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1073,3,498,'热套大护环,风扇及相关试验,装叶片,转子驳运返厂','498',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1074,3,499,'热套大护环,风扇及相关试验,油漆','499',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1075,3,500,'出厂校调,通风试验,发运至临港','500',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1076,3,501,'气密,出厂试验,装箱发运','501',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1077,3,502,'开箱,电气试验,外观检查,上车校调','502',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1078,3,503,'拆叶片,拆大护环,拆端部垫块','503',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1079,3,504,'拆槽锲,线圈','504',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1080,3,505,'转子拆平衡螺钉,清理','505',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1081,3,506,'线圈打磨','506',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1082,3,507,'线圈焊接','507',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1083,3,508,'线圈贴绝缘修复','508',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1084,3,509,'重新嵌线','509',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1085,3,510,'烘压','510',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1086,3,511,'套护环,试验,装叶片','511',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1087,3,512,'出厂校调,气密,通风,出厂试验,装箱发运','512',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1088,3,513,'端部线圈加工','513',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1089,3,514,'返厂转子开箱检查,电气试验','514',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1090,3,515,'转子进厂校调,护环退漆,拆风扇叶片','515',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1091,3,516,'拆风扇座,大护环,敲出槽楔','516',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1092,3,517,'护环中心环进行加工,增加钢弹簧孔','517',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1093,3,518,'拆除全部线圈','518',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1094,3,519,'转子槽口扩槽','519',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1095,3,520,'拆除平衡螺钉','520',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1096,3,521,'嵌线','521',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1097,3,522,'烘压,冷却,拆工装','522',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1098,3,523,'配楔下垫条,敲槽楔,配木块,车止口,包护环绝缘','523',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1099,3,524,'套护环,套风扇座','524',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1100,3,525,'转子动平衡,超速,油漆','525',NULL,NULL,0,'1','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1101,3,526,'出厂校调,气密,通风,出厂试验,','526',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1102,3,527,'叶片处理','527',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1103,3,528,'装箱','528',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1104,3,529,'定子铁心检查','529',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1105,3,530,'定子线圈嵌线检查','530',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1106,3,531,'定子接线检查','531',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1107,3,532,'定子绝缘检查','532',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1108,3,533,'定子总装检查','533',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1109,2,124,'定子铁心检查','124',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1110,2,125,'定子线圈嵌线检查','125',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1111,2,126,'定子接线检查','126',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1112,2,127,'定子绝缘检查','127',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
INSERT INTO public.sf_dict_data ("dict_code","dict_id","dict_sort","dict_label","dict_value","css_class","list_class","is_default","status","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (1113,2,128,'定子总装检查','128',NULL,NULL,0,'0','0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,NULL);
-- sf_dict_ref: 31 seed rows; only del_flag=0, no development audit identity.
INSERT INTO public.sf_dict_ref ("ref_id","dict_id","menu_id","create_by","create_user_id","create_time") VALUES (4,7,100,'',NULL,CURRENT_TIMESTAMP);
INSERT INTO public.sf_dict_ref ("ref_id","dict_id","menu_id","create_by","create_user_id","create_time") VALUES (9,6,100,'',NULL,CURRENT_TIMESTAMP);
INSERT INTO public.sf_dict_ref ("ref_id","dict_id","menu_id","create_by","create_user_id","create_time") VALUES (16,9,154,'',NULL,CURRENT_TIMESTAMP);
INSERT INTO public.sf_dict_ref ("ref_id","dict_id","menu_id","create_by","create_user_id","create_time") VALUES (21,12,169,'',NULL,CURRENT_TIMESTAMP);
INSERT INTO public.sf_dict_ref ("ref_id","dict_id","menu_id","create_by","create_user_id","create_time") VALUES (22,7,151,'',NULL,CURRENT_TIMESTAMP);
INSERT INTO public.sf_dict_ref ("ref_id","dict_id","menu_id","create_by","create_user_id","create_time") VALUES (23,6,151,'',NULL,CURRENT_TIMESTAMP);
INSERT INTO public.sf_dict_ref ("ref_id","dict_id","menu_id","create_by","create_user_id","create_time") VALUES (25,14,158,'',NULL,CURRENT_TIMESTAMP);
INSERT INTO public.sf_dict_ref ("ref_id","dict_id","menu_id","create_by","create_user_id","create_time") VALUES (26,14,154,'',NULL,CURRENT_TIMESTAMP);
INSERT INTO public.sf_dict_ref ("ref_id","dict_id","menu_id","create_by","create_user_id","create_time") VALUES (32,11,154,'',NULL,CURRENT_TIMESTAMP);
INSERT INTO public.sf_dict_ref ("ref_id","dict_id","menu_id","create_by","create_user_id","create_time") VALUES (33,13,158,'',NULL,CURRENT_TIMESTAMP);
INSERT INTO public.sf_dict_ref ("ref_id","dict_id","menu_id","create_by","create_user_id","create_time") VALUES (34,13,154,'',NULL,CURRENT_TIMESTAMP);
INSERT INTO public.sf_dict_ref ("ref_id","dict_id","menu_id","create_by","create_user_id","create_time") VALUES (39,10,154,'',NULL,CURRENT_TIMESTAMP);
INSERT INTO public.sf_dict_ref ("ref_id","dict_id","menu_id","create_by","create_user_id","create_time") VALUES (54,4,273,'',NULL,CURRENT_TIMESTAMP);
INSERT INTO public.sf_dict_ref ("ref_id","dict_id","menu_id","create_by","create_user_id","create_time") VALUES (55,5,273,'',NULL,CURRENT_TIMESTAMP);
INSERT INTO public.sf_dict_ref ("ref_id","dict_id","menu_id","create_by","create_user_id","create_time") VALUES (118,15,265,'',NULL,CURRENT_TIMESTAMP);
INSERT INTO public.sf_dict_ref ("ref_id","dict_id","menu_id","create_by","create_user_id","create_time") VALUES (131,1,144,'',NULL,CURRENT_TIMESTAMP);
INSERT INTO public.sf_dict_ref ("ref_id","dict_id","menu_id","create_by","create_user_id","create_time") VALUES (132,1,152,'',NULL,CURRENT_TIMESTAMP);
INSERT INTO public.sf_dict_ref ("ref_id","dict_id","menu_id","create_by","create_user_id","create_time") VALUES (133,1,164,'',NULL,CURRENT_TIMESTAMP);
INSERT INTO public.sf_dict_ref ("ref_id","dict_id","menu_id","create_by","create_user_id","create_time") VALUES (134,1,151,'',NULL,CURRENT_TIMESTAMP);
INSERT INTO public.sf_dict_ref ("ref_id","dict_id","menu_id","create_by","create_user_id","create_time") VALUES (135,1,154,'',NULL,CURRENT_TIMESTAMP);
INSERT INTO public.sf_dict_ref ("ref_id","dict_id","menu_id","create_by","create_user_id","create_time") VALUES (136,1,157,'',NULL,CURRENT_TIMESTAMP);
INSERT INTO public.sf_dict_ref ("ref_id","dict_id","menu_id","create_by","create_user_id","create_time") VALUES (137,1,169,'',NULL,CURRENT_TIMESTAMP);
INSERT INTO public.sf_dict_ref ("ref_id","dict_id","menu_id","create_by","create_user_id","create_time") VALUES (138,1,158,'',NULL,CURRENT_TIMESTAMP);
INSERT INTO public.sf_dict_ref ("ref_id","dict_id","menu_id","create_by","create_user_id","create_time") VALUES (143,3,144,'',NULL,CURRENT_TIMESTAMP);
INSERT INTO public.sf_dict_ref ("ref_id","dict_id","menu_id","create_by","create_user_id","create_time") VALUES (144,3,156,'',NULL,CURRENT_TIMESTAMP);
INSERT INTO public.sf_dict_ref ("ref_id","dict_id","menu_id","create_by","create_user_id","create_time") VALUES (145,3,157,'',NULL,CURRENT_TIMESTAMP);
INSERT INTO public.sf_dict_ref ("ref_id","dict_id","menu_id","create_by","create_user_id","create_time") VALUES (146,3,169,'',NULL,CURRENT_TIMESTAMP);
INSERT INTO public.sf_dict_ref ("ref_id","dict_id","menu_id","create_by","create_user_id","create_time") VALUES (147,2,144,'',NULL,CURRENT_TIMESTAMP);
INSERT INTO public.sf_dict_ref ("ref_id","dict_id","menu_id","create_by","create_user_id","create_time") VALUES (148,2,156,'',NULL,CURRENT_TIMESTAMP);
INSERT INTO public.sf_dict_ref ("ref_id","dict_id","menu_id","create_by","create_user_id","create_time") VALUES (149,2,157,'',NULL,CURRENT_TIMESTAMP);
INSERT INTO public.sf_dict_ref ("ref_id","dict_id","menu_id","create_by","create_user_id","create_time") VALUES (275,3,152,'',NULL,CURRENT_TIMESTAMP);
-- sys_workflow_config: 7 seed rows; only del_flag=0, no development audit identity.
INSERT INTO public.sys_workflow_config ("config_id","flow_code","flow_name","form_type","form_key","version","manager_user_id","manager_user_name","status","config_json","config_fingerprint","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (100,'WF_LXD','工作联系单审批流',221,1,'',NULL,'',1,'{"sections":[{"key":"stage1_info","name":"信息录入","required":true},{"key":"stage2_pm","name":"项目经理协调","required":true},{"key":"stage3_biz","name":"业务部门处理","required":true},{"key":"stage4_audit","name":"审核","required":true}],"nodes":[{"name":"信息录入","type":0,"operatorStrategy":"all","sectionKeys":["stage1_info"],"actions":["submit","withdraw","transfer","communicate","cc"],"allowReject":false,"deadlineDays":0,"nodeCode":"NODE_1","signMode":0,"submitButtonText":"","ccEnabled":true,"ccTiming":"node_completed","role":"","operatorConfigs":{},"operatorUsers":[],"operatorUserIds":[],"operatorRules":[],"assignees":[],"ccTargets":[],"ccTargetIds":[],"ccAssignees":[]},{"name":"项目经理协调","type":1,"operatorStrategy":"department","sectionKeys":["stage2_pm"],"actions":["submit","reject","transfer","communicate","cc"],"allowReject":true,"deadlineDays":2,"nodeCode":"NODE_2","signMode":0,"submitButtonText":"","ccEnabled":true,"ccTiming":"node_completed","role":"","operatorConfigs":{},"operatorUsers":[],"operatorUserIds":[],"operatorRules":[],"assignees":[],"ccTargets":[],"ccTargetIds":[],"ccAssignees":[]},{"name":"业务部门处理","type":0,"operatorStrategy":"department","sectionKeys":["stage3_biz"],"actions":["submit","withdraw","transfer","communicate","cc"],"allowReject":false,"deadlineDays":5,"nodeCode":"NODE_3","signMode":0,"submitButtonText":"","ccEnabled":true,"ccTiming":"node_completed","role":"","operatorConfigs":{},"operatorUsers":[],"operatorUserIds":[],"operatorRules":[],"assignees":[],"ccTargets":[],"ccTargetIds":[],"ccAssignees":[]},{"name":"审核","type":1,"operatorStrategy":"department","sectionKeys":["stage4_audit"],"actions":["submit","reject","communicate","cc"],"allowReject":true,"deadlineDays":3,"nodeCode":"NODE_4","signMode":0,"submitButtonText":"","ccEnabled":true,"ccTiming":"node_completed","role":"","operatorConfigs":{},"operatorUsers":[],"operatorUserIds":[],"operatorRules":[],"assignees":[],"ccTargets":[],"ccTargetIds":[],"ccAssignees":[]},{"nodeCode":"COMPLETED","name":"完成","type":3,"actions":[],"allowReject":false,"sectionKeys":[],"deadlineDays":0,"role":"","operatorConfigs":{},"operatorUsers":[],"operatorUserIds":[],"operatorRules":[],"assignees":[],"ccTargets":[],"ccTargetIds":[],"ccAssignees":[]}],"areaQualityMap":[]}',NULL,'0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'信息录入 → 项目经理协调(2天)→ 业务部门处理(5天)→ 审核关闭 → 完成;与"工作联系单"业务页四个业务节点一致.');
INSERT INTO public.sys_workflow_config ("config_id","flow_code","flow_name","form_type","form_key","version","manager_user_id","manager_user_name","status","config_json","config_fingerprint","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (101,'WF_QMJZ','质量监装放行审批流',155,2,'',NULL,'',1,'{"sections":[{"key":"logistics_basic","name":"物流发起","required":true},{"key":"prep_files","name":"放行准备","required":true},{"key":"external_files","name":"质量放行","required":true},{"key":"approval_parallel","name":"审批放行","required":false},{"key":"monitor_approval","name":"审批确认","required":true},{"key":"monitor_preparation","name":"监装准备","required":true},{"key":"monitor_return","name":"监装执行","required":true},{"key":"monitor_confirmation","name":"监装审批放行","required":false},{"key":"monitor_release_approval","name":"监装审批确认","required":true}],"nodes":[{"name":"物流发起","type":0,"actions":["submit","withdraw","transfer","communicate"],"ccTiming":"","nodeCode":"LOGISTICS_START","signMode":0,"ccEnabled":false,"allowReject":false,"sectionKeys":["logistics_basic"],"deadlineDays":0,"operatorStrategy":0,"submitButtonText":"","role":"","operatorConfigs":{},"operatorUsers":[],"operatorUserIds":[],"operatorRules":[],"assignees":[],"ccTargets":[],"ccTargetIds":[],"ccAssignees":[]},{"name":"放行准备","type":0,"actions":["submit","withdraw","transfer","communicate"],"ccTiming":"","nodeCode":"RELEASE_PREPARATION","signMode":0,"ccEnabled":false,"allowReject":false,"sectionKeys":["prep_files"],"deadlineDays":3,"operatorStrategy":3,"submitButtonText":"","role":"","operatorConfigs":{},"operatorUsers":[],"operatorUserIds":[],"operatorRules":[],"assignees":[],"ccTargets":[],"ccTargetIds":[],"ccAssignees":[]},{"name":"质量放行","type":0,"actions":["submit","withdraw","transfer","communicate"],"ccTiming":"","nodeCode":"EXTERNAL_INSPECTION","signMode":0,"ccEnabled":false,"allowReject":false,"sectionKeys":["external_files"],"deadlineDays":5,"operatorStrategy":3,"submitButtonText":"","role":"","operatorConfigs":{},"operatorUsers":[],"operatorUserIds":[],"operatorRules":[],"assignees":[],"ccTargets":[],"ccTargetIds":[],"ccAssignees":[]},{"name":"审批放行","type":0,"actions":["submit","withdraw","reject","transfer","communicate"],"ccTiming":"","nodeCode":"APPROVAL_RELEASE","optional":false,"signMode":0,"ccEnabled":false,"allowReject":true,"sectionKeys":["approval_parallel"],"deadlineDays":3,"operatorStrategy":3,"submitButtonText":"","role":"","operatorConfigs":{},"operatorUsers":[],"operatorUserIds":[],"operatorRules":[],"assignees":[],"ccTargets":[],"ccTargetIds":[],"ccAssignees":[]},{"name":"审批确认","type":1,"actions":["submit","reject","communicate"],"ccTiming":"","nodeCode":"APPROVAL_CONFIRM","optional":false,"signMode":0,"ccEnabled":false,"allowReject":true,"sectionKeys":["monitor_approval"],"deadlineDays":3,"operatorStrategy":3,"submitButtonText":"","role":"","operatorConfigs":{},"operatorUsers":[],"operatorUserIds":[],"operatorRules":[],"assignees":[],"ccTargets":[],"ccTargetIds":[],"ccAssignees":[]},{"name":"监装准备","type":0,"actions":["submit","withdraw","reject","rollback","transfer","communicate"],"ccTiming":"","nodeCode":"MONITOR_PREPARATION","signMode":0,"ccEnabled":false,"allowReject":true,"sectionKeys":["monitor_preparation"],"deadlineDays":3,"operatorStrategy":3,"submitButtonText":"","rollbackRule":{"range":"allPrevious","resubmitMode":"normal"},"role":"","operatorConfigs":{},"operatorUsers":[],"operatorUserIds":[],"operatorRules":[],"assignees":[],"ccTargets":[],"ccTargetIds":[],"ccAssignees":[]},{"name":"监装执行","type":0,"actions":["submit","withdraw","reject","rollback","transfer","communicate"],"ccTiming":"","nodeCode":"MONITOR_RETURN","signMode":0,"ccEnabled":false,"allowReject":true,"sectionKeys":["monitor_return"],"deadlineDays":5,"operatorStrategy":3,"submitButtonText":"","rollbackRule":{"range":"allPrevious","resubmitMode":"normal"},"role":"","operatorConfigs":{},"operatorUsers":[],"operatorUserIds":[],"operatorRules":[],"assignees":[],"ccTargets":[],"ccTargetIds":[],"ccAssignees":[]},{"name":"监装审批放行","type":0,"actions":["submit","withdraw","reject","transfer","communicate"],"ccTiming":"","nodeCode":"MONITOR_APPROVAL_RELEASE","optional":false,"signMode":0,"ccEnabled":false,"allowReject":true,"sectionKeys":["monitor_confirmation"],"deadlineDays":3,"operatorStrategy":3,"submitButtonText":"","role":"","operatorConfigs":{},"operatorUsers":[],"operatorUserIds":[],"operatorRules":[],"assignees":[],"ccTargets":[],"ccTargetIds":[],"ccAssignees":[]},{"name":"监装审批确认","type":1,"actions":["submit","withdraw","reject","rollback","communicate"],"ccTiming":"","nodeCode":"MONITOR_APPROVAL_CONFIRM","optional":false,"signMode":0,"ccEnabled":false,"allowReject":true,"sectionKeys":["monitor_release_approval"],"deadlineDays":3,"operatorStrategy":3,"submitButtonText":"","rollbackRule":{"range":"allPrevious","resubmitMode":"normal"},"role":"","operatorConfigs":{},"operatorUsers":[],"operatorUserIds":[],"operatorRules":[],"assignees":[],"ccTargets":[],"ccTargetIds":[],"ccAssignees":[]},{"nodeCode":"COMPLETED","name":"完成","type":3,"actions":[],"allowReject":false,"sectionKeys":[],"deadlineDays":0,"role":"","operatorConfigs":{},"operatorUsers":[],"operatorUserIds":[],"operatorRules":[],"assignees":[],"ccTargets":[],"ccTargetIds":[],"ccAssignees":[]}],"areaQualityMap":[]}',NULL,'0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'v3.0 八节点流程;两个合并审批节点由监造专员办理,项目经理上传附件.');
INSERT INTO public.sys_workflow_config ("config_id","flow_code","flow_name","form_type","form_key","version","manager_user_id","manager_user_name","status","config_json","config_fingerprint","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (102,'WF_RCA','意见整改单 处理流程',156,3,'',NULL,'',1,'{"sections":[{"key":"problem","name":"问题登记","required":true},{"key":"analysis","name":"组织原因分析","required":true},{"key":"duty_measure","name":"责任判定与纠正措施","required":true},{"key":"close_verify","name":"关闭验证","required":true}],"nodes":[{"name":"问题登记","type":0,"actions":["submit","withdraw","transfer","communicate"],"ccTiming":"","nodeCode":"PROBLEM","signMode":0,"ccEnabled":false,"allowReject":false,"sectionKeys":["problem"],"deadlineDays":0,"operatorStrategy":0,"submitButtonText":"提交至组织原因分析","role":"","operatorConfigs":{},"operatorUsers":[],"operatorUserIds":[],"operatorRules":[],"assignees":[],"ccTargets":[],"ccTargetIds":[],"ccAssignees":[]},{"name":"组织原因分析","type":0,"actions":["submit","withdraw","transfer","communicate"],"ccTiming":"","nodeCode":"ANALYSIS","signMode":1,"ccEnabled":false,"allowReject":false,"sectionKeys":["analysis"],"deadlineDays":7,"operatorStrategy":7,"submitButtonText":"提交至责任判定与纠正措施","role":"","operatorConfigs":{},"operatorUsers":[],"operatorUserIds":[],"operatorRules":[],"assignees":[],"ccTargets":[],"ccTargetIds":[],"ccAssignees":[]},{"name":"责任判定与纠正措施","type":0,"actions":["submit","withdraw","transfer","communicate"],"ccTiming":"","nodeCode":"DUTY_MEASURE","signMode":1,"ccEnabled":false,"allowReject":false,"sectionKeys":["duty_measure"],"deadlineDays":14,"operatorStrategy":7,"submitButtonText":"提交至关闭验证","role":"","operatorConfigs":{},"operatorUsers":[],"operatorUserIds":[],"operatorRules":[],"assignees":[],"ccTargets":[],"ccTargetIds":[],"ccAssignees":[]},{"name":"关闭验证","type":0,"actions":["submit","reject","communicate"],"ccTiming":"","nodeCode":"CLOSE_VERIFY","signMode":0,"ccEnabled":false,"allowReject":true,"sectionKeys":["close_verify"],"deadlineDays":3,"operatorStrategy":7,"submitButtonText":"提交","role":"","operatorConfigs":{},"operatorUsers":[],"operatorUserIds":[],"operatorRules":[],"assignees":[],"ccTargets":[],"ccTargetIds":[],"ccAssignees":[]},{"nodeCode":"COMPLETED","name":"完成","type":3,"actions":[],"allowReject":false,"sectionKeys":[],"deadlineDays":0,"role":"","operatorConfigs":{},"operatorUsers":[],"operatorUserIds":[],"operatorRules":[],"assignees":[],"ccTargets":[],"ccTargetIds":[],"ccAssignees":[]}],"areaQualityMap":[]}',NULL,'0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'五业务节点流程已启用;历史实例快照保持不变');
INSERT INTO public.sys_workflow_config ("config_id","flow_code","flow_name","form_type","form_key","version","manager_user_id","manager_user_name","status","config_json","config_fingerprint","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (103,'WF_JZTZ','见证通知审批流',157,4,'',NULL,'',1,'{"sections":[{"key":"notice_entry","name":"见证通知信息录入","required":true},{"key":"cust_attend","name":"客户出席人员安排","required":true},{"key":"int_attend","name":"内部出席人员安排","required":true},{"key":"exec_entry","name":"见证执行信息录入","required":true},{"key":"notice_close","name":"审核关闭","required":true}],"nodes":[{"name":"见证通知信息录入","note":"（工区填写）","type":0,"operatorStrategy":"all","sectionKeys":["notice_entry"],"actions":["submit","withdraw","transfer","communicate"],"allowReject":false,"deadlineDays":0,"nodeCode":"NODE_1","signMode":0,"submitButtonText":"","ccEnabled":false,"ccTiming":"","role":"","operatorConfigs":{},"operatorUsers":[],"operatorUserIds":[],"operatorRules":[],"assignees":[],"ccTargets":[],"ccTargetIds":[],"ccAssignees":[]},{"name":"客户出席人员安排","note":"（质控监造填写 · 同步外部监理）","type":0,"operatorStrategy":"department","sectionKeys":["cust_attend"],"actions":["submit","withdraw","transfer","communicate"],"allowReject":false,"deadlineDays":3,"nodeCode":"NODE_2","signMode":0,"submitButtonText":"","ccEnabled":false,"ccTiming":"","role":"","operatorConfigs":{},"operatorUsers":[],"operatorUserIds":[],"operatorRules":[],"assignees":[],"ccTargets":[],"ccTargetIds":[],"ccAssignees":[]},{"name":"内部出席人员安排","note":"（制造质控填写）","type":0,"operatorStrategy":"department","sectionKeys":["int_attend"],"actions":["submit","withdraw","transfer","communicate"],"allowReject":false,"deadlineDays":3,"nodeCode":"NODE_3","signMode":0,"submitButtonText":"","ccEnabled":false,"ccTiming":"","role":"","operatorConfigs":{},"operatorUsers":[],"operatorUserIds":[],"operatorRules":[],"assignees":[],"ccTargets":[],"ccTargetIds":[],"ccAssignees":[]},{"name":"见证执行信息录入","note":"（制造质控填写 · 现场结束后）","type":0,"operatorStrategy":"department","sectionKeys":["exec_entry"],"actions":["submit","withdraw","transfer","communicate"],"allowReject":false,"deadlineDays":5,"nodeCode":"NODE_4","signMode":0,"submitButtonText":"","ccEnabled":false,"ccTiming":"","role":"","operatorConfigs":{},"operatorUsers":[],"operatorUserIds":[],"operatorRules":[],"assignees":[],"ccTargets":[],"ccTargetIds":[],"ccAssignees":[]},{"name":"审核关闭","note":"（监造管理 · 关闭后抄送相关人员）","type":1,"operatorStrategy":"department","sectionKeys":["notice_close"],"actions":["submit","reject","communicate"],"allowReject":true,"deadlineDays":3,"nodeCode":"NODE_5","signMode":0,"submitButtonText":"","ccEnabled":false,"ccTiming":"","role":"","operatorConfigs":{},"operatorUsers":[],"operatorUserIds":[],"operatorRules":[],"assignees":[],"ccTargets":[],"ccTargetIds":[],"ccAssignees":[]},{"nodeCode":"NODE_6","name":"完成","type":3,"actions":[],"allowReject":false,"sectionKeys":[],"deadlineDays":0,"role":"","operatorConfigs":{},"operatorUsers":[],"operatorUserIds":[],"operatorRules":[],"assignees":[],"ccTargets":[],"ccTargetIds":[],"ccAssignees":[]}],"areaQualityMap":[]}',NULL,'0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'见证通知信息录入 → 客户出席人员安排 → 内部出席人员安排 → 见证执行信息录入 → 审核关闭 → 完成;与"见证通知管理"业务页五节点一致;首次提交后关联见证计划台账切为"待执行",审核关闭后切为"已完成".');
INSERT INTO public.sys_workflow_config ("config_id","flow_code","flow_name","form_type","form_key","version","manager_user_id","manager_user_name","status","config_json","config_fingerprint","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (104,'WF_JZJH','厂内见证计划下达流',158,5,'',NULL,'',1,'{"sections":[{"key":"plan_basic","name":"计划基础信息","required":true},{"key":"notice_ready","name":"通知准备","required":false}],"nodes":[{"nodeCode":"SUBMIT","name":"提交","type":0,"operatorStrategy":0,"sectionKeys":["plan_basic"],"actions":["submit","withdraw"],"allowReject":false,"deadlineDays":0,"signMode":0,"submitButtonText":"","ccEnabled":false,"ccTiming":"","role":"","operatorConfigs":{},"operatorUsers":[],"operatorUserIds":[],"operatorRules":[],"assignees":[],"ccTargets":[],"ccTargetIds":[],"ccAssignees":[]},{"nodeCode":"NOTICE_READY","name":"待发通知单","type":1,"operatorStrategy":3,"sectionKeys":["notice_ready"],"actions":["submit","reject","rollback","transfer","communicate","generateNotice"],"allowReject":true,"deadlineDays":3,"signMode":0,"submitButtonText":"","ccEnabled":false,"ccTiming":"","rollbackRule":{"range":"allPrevious","resubmitMode":"normal"},"role":"","operatorConfigs":{},"operatorUsers":[],"operatorUserIds":[],"operatorRules":[],"assignees":[],"ccTargets":[],"ccTargetIds":[],"ccAssignees":[]},{"nodeCode":"COMPLETED","name":"完成","type":3,"actions":[],"allowReject":false,"sectionKeys":[],"deadlineDays":0,"role":"","operatorConfigs":{},"operatorUsers":[],"operatorUserIds":[],"operatorRules":[],"assignees":[],"ccTargets":[],"ccTargetIds":[],"ccAssignees":[]}],"areaQualityMap":[]}',NULL,'0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'提交下达 → 待发通知单 → 完成;历史实例继续使用自身冻结快照.');
INSERT INTO public.sys_workflow_config ("config_id","flow_code","flow_name","form_type","form_key","version","manager_user_id","manager_user_name","status","config_json","config_fingerprint","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (105,'WF_HDZL','核电质量计划审批流',153,0,'',NULL,'',1,'{"sections":[{"key":"cover","name":"封面信息","required":true},{"key":"process","name":"质量计划明细","required":true},{"key":"change","name":"升版记录","required":false},{"key":"review","name":"评审意见","required":true}],"nodes":[{"name":"导入分发","type":0,"actions":["submit","withdraw","transfer","communicate"],"nodeCode":"IMPORT_DISTRIBUTION","signMode":0,"allowReject":false,"sectionKeys":["cover","process"],"deadlineDays":0,"operatorStrategy":"all","submitButtonText":"分发至工艺编制","ccEnabled":false,"ccTiming":"","role":"","operatorConfigs":{},"operatorUsers":[],"operatorUserIds":[],"operatorRules":[],"assignees":[],"ccTargets":[],"ccTargetIds":[],"ccAssignees":[]},{"name":"工艺编制","type":0,"actions":["submit","withdraw","transfer","communicate"],"nodeCode":"PROCESS_PREPARATION","signMode":0,"allowReject":false,"sectionKeys":["cover","process","change"],"deadlineDays":7,"operatorStrategy":"department","submitButtonText":"分发至工艺内部编审核","ccEnabled":false,"ccTiming":"","role":"","operatorConfigs":{},"operatorUsers":[],"operatorUserIds":[],"operatorRules":[],"assignees":[],"ccTargets":[],"ccTargetIds":[],"ccAssignees":[]},{"name":"工艺内部编审核","type":1,"actions":["submit","reject","transfer","communicate"],"nodeCode":"PROCESS_INTERNAL_REVIEW","signMode":0,"allowReject":true,"sectionKeys":["review"],"deadlineDays":3,"operatorStrategy":"initiatorDepartmentAssignee","submitButtonText":"分发至工艺内部编批准","ccEnabled":false,"ccTiming":"","role":"","operatorConfigs":{},"operatorUsers":[],"operatorUserIds":[],"operatorRules":[],"assignees":[],"ccTargets":[],"ccTargetIds":[],"ccAssignees":[]},{"name":"工艺内部编批准","type":1,"actions":["submit","reject","transfer","communicate"],"nodeCode":"PROCESS_INTERNAL_APPROVAL","signMode":0,"allowReject":true,"sectionKeys":["review"],"deadlineDays":3,"operatorStrategy":"initiatorDepartmentAssignee","submitButtonText":"分发至质控会签","ccEnabled":false,"ccTiming":"","role":"","operatorConfigs":{},"operatorUsers":[],"operatorUserIds":[],"operatorRules":[],"assignees":[],"ccTargets":[],"ccTargetIds":[],"ccAssignees":[]},{"name":"质控会签","type":1,"actions":["submit","reject","transfer","communicate"],"nodeCode":"QUALITY_COUNTERSIGN","signMode":1,"allowReject":true,"sectionKeys":["review"],"deadlineDays":3,"operatorStrategy":"department","submitButtonText":"提交","ccEnabled":false,"ccTiming":"","role":"","operatorConfigs":{},"operatorUsers":[],"operatorUserIds":[],"operatorRules":[],"assignees":[],"ccTargets":[],"ccTargetIds":[],"ccAssignees":[]},{"nodeCode":"COMPLETED","name":"完成","type":3,"actions":[],"allowReject":false,"sectionKeys":[],"deadlineDays":0,"role":"","operatorConfigs":{},"operatorUsers":[],"operatorUserIds":[],"operatorRules":[],"assignees":[],"ccTargets":[],"ccTargetIds":[],"ccAssignees":[]}],"areaQualityMap":[]}',NULL,'0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'导入分发 → 工艺编制 → 工艺内部编审核 → 工艺内部编批准 → 质控会签 → 完成;办理人,部门,角色均使用真实基础数据ID.');
INSERT INTO public.sys_workflow_config ("config_id","flow_code","flow_name","form_type","form_key","version","manager_user_id","manager_user_name","status","config_json","config_fingerprint","del_flag","create_by","create_user_id","create_time","update_by","update_user_id","update_time","remark") VALUES (124,'WF_ZHZLBGD','中核质量计划变更单流程',189,6,'',NULL,'',1,'{"sections":[{"key":"change_apply","name":"变更申请","required":true},{"key":"supplier_review","name":"审核确认","required":true},{"key":"supplier_approval","name":"批准确认","required":true},{"key":"supervision_confirm","name":"监造确认","required":true}],"nodes":[{"name":"变更申请编制","type":0,"actions":["submit","withdraw"],"nodeCode":"CHANGE_DRAFT","signMode":0,"allowReject":false,"sectionKeys":["change_apply"],"deadlineDays":0,"operatorStrategy":"all","submitButtonText":"提交至审核确认","ccEnabled":false,"ccTiming":"","role":"","operatorConfigs":{},"operatorUsers":[],"operatorUserIds":[],"operatorRules":[],"assignees":[],"ccTargets":[],"ccTargetIds":[],"ccAssignees":[]},{"name":"审核确认","type":1,"actions":["submit","reject"],"nodeCode":"SUPPLIER_REVIEW","signMode":0,"allowReject":true,"sectionKeys":["supplier_review"],"deadlineDays":3,"operatorStrategy":"department","submitButtonText":"提交至批准确认","ccEnabled":false,"ccTiming":"","role":"","operatorConfigs":{},"operatorUsers":[],"operatorUserIds":[],"operatorRules":[],"assignees":[],"ccTargets":[],"ccTargetIds":[],"ccAssignees":[]},{"name":"批准确认","type":1,"actions":["submit","reject"],"nodeCode":"SUPPLIER_APPROVAL","signMode":0,"allowReject":true,"sectionKeys":["supplier_approval"],"deadlineDays":3,"operatorStrategy":"role","submitButtonText":"提交至监造确认","ccEnabled":false,"ccTiming":"","role":"","operatorConfigs":{},"operatorUsers":[],"operatorUserIds":[],"operatorRules":[],"assignees":[],"ccTargets":[],"ccTargetIds":[],"ccAssignees":[]},{"name":"监造确认","type":1,"actions":["reject","submit","withdraw"],"nodeCode":"SUPERVISION_CONFIRM","signMode":0,"allowReject":true,"sectionKeys":["supervision_confirm"],"deadlineDays":3,"operatorStrategy":"role","submitButtonText":"提交","ccEnabled":false,"ccTiming":"","role":"","operatorConfigs":{},"operatorUsers":[],"operatorUserIds":[],"operatorRules":[],"assignees":[],"ccTargets":[],"ccTargetIds":[],"ccAssignees":[]},{"nodeCode":"COMPLETED","name":"完成","type":3,"actions":[],"allowReject":false,"sectionKeys":[],"deadlineDays":0,"role":"","operatorConfigs":{},"operatorUsers":[],"operatorUserIds":[],"operatorRules":[],"assignees":[],"ccTargets":[],"ccTargetIds":[],"ccAssignees":[]}],"areaQualityMap":[]}',NULL,'0','',NULL,CURRENT_TIMESTAMP,'',NULL,CURRENT_TIMESTAMP,'变更申请编制 → 编审签确认 → 监造确认 → 完成。');


UPDATE public.sf_dict_type t SET menu_id=m.target_id FROM reset_menu_map m WHERE t.menu_id=m.source_id;
UPDATE public.sf_dict_ref r SET menu_id=m.target_id FROM reset_menu_map m WHERE r.menu_id=m.source_id;
UPDATE public.sys_workflow_config c SET form_type=m.target_id FROM reset_menu_map m WHERE c.form_type=m.source_id;

-- 原生 pg_dump post-data：恢复主键、索引、约束和触发器。
--
-- PostgreSQL database dump
--


-- Dumped from database version 18.6
-- Dumped by pg_dump version 18.6


--
-- Name: sf_cnnc_quality_plan_change sf_cnnc_quality_plan_change_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sf_cnnc_quality_plan_change
    ADD CONSTRAINT sf_cnnc_quality_plan_change_pkey PRIMARY KEY (change_id);


--
-- Name: sf_component_plan_detail sf_component_plan_detail_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sf_component_plan_detail
    ADD CONSTRAINT sf_component_plan_detail_pkey PRIMARY KEY (detail_id);


--
-- Name: sf_component_plan sf_component_plan_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sf_component_plan
    ADD CONSTRAINT sf_component_plan_pkey PRIMARY KEY (plan_id);


--
-- Name: sf_dict_data sf_dict_data_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sf_dict_data
    ADD CONSTRAINT sf_dict_data_pkey PRIMARY KEY (dict_code);


--
-- Name: sf_dict_ref sf_dict_ref_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sf_dict_ref
    ADD CONSTRAINT sf_dict_ref_pkey PRIMARY KEY (ref_id);


--
-- Name: sf_dict_type sf_dict_type_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sf_dict_type
    ADD CONSTRAINT sf_dict_type_pkey PRIMARY KEY (dict_id);


--
-- Name: sf_dispatch_import_log_error sf_dispatch_import_log_error_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sf_dispatch_import_log_error
    ADD CONSTRAINT sf_dispatch_import_log_error_pkey PRIMARY KEY (error_id);


--
-- Name: sf_dispatch_import_log sf_dispatch_import_log_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sf_dispatch_import_log
    ADD CONSTRAINT sf_dispatch_import_log_pkey PRIMARY KEY (log_id);


--
-- Name: sf_dispatch_plan_detail sf_dispatch_plan_detail_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sf_dispatch_plan_detail
    ADD CONSTRAINT sf_dispatch_plan_detail_pkey PRIMARY KEY (detail_id);


--
-- Name: sf_dispatch_plan sf_dispatch_plan_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sf_dispatch_plan
    ADD CONSTRAINT sf_dispatch_plan_pkey PRIMARY KEY (plan_id);


--
-- Name: sf_document_archive_attachment sf_document_archive_attachment_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sf_document_archive_attachment
    ADD CONSTRAINT sf_document_archive_attachment_pkey PRIMARY KEY (attachment_id);


--
-- Name: sf_document_archive_package sf_document_archive_package_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sf_document_archive_package
    ADD CONSTRAINT sf_document_archive_package_pkey PRIMARY KEY (package_id);


--
-- Name: sf_document_archive_point sf_document_archive_point_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sf_document_archive_point
    ADD CONSTRAINT sf_document_archive_point_pkey PRIMARY KEY (point_id);


--
-- Name: sf_dqt_upload_record sf_dqt_upload_record_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sf_dqt_upload_record
    ADD CONSTRAINT sf_dqt_upload_record_pkey PRIMARY KEY (upload_id);


--
-- Name: sf_internal_witness_plan sf_internal_witness_plan_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sf_internal_witness_plan
    ADD CONSTRAINT sf_internal_witness_plan_pkey PRIMARY KEY (plan_id);


--
-- Name: sf_kb_attachment_access_audit sf_kb_attachment_access_audit_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sf_kb_attachment_access_audit
    ADD CONSTRAINT sf_kb_attachment_access_audit_pkey PRIMARY KEY (audit_id);


--
-- Name: sf_kb_attachment sf_kb_attachment_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sf_kb_attachment
    ADD CONSTRAINT sf_kb_attachment_pkey PRIMARY KEY (attachment_id);


--
-- Name: sf_kb_document sf_kb_document_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sf_kb_document
    ADD CONSTRAINT sf_kb_document_pkey PRIMARY KEY (document_id);


--
-- Name: sf_kb_document_revision sf_kb_document_revision_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sf_kb_document_revision
    ADD CONSTRAINT sf_kb_document_revision_pkey PRIMARY KEY (revision_id);


--
-- Name: sf_kb_document_tag sf_kb_document_tag_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sf_kb_document_tag
    ADD CONSTRAINT sf_kb_document_tag_pkey PRIMARY KEY (tag_id);


--
-- Name: sf_kb_migration_state sf_kb_migration_state_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sf_kb_migration_state
    ADD CONSTRAINT sf_kb_migration_state_pkey PRIMARY KEY (migration_key);


--
-- Name: sf_kb_search_daily sf_kb_search_daily_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sf_kb_search_daily
    ADD CONSTRAINT sf_kb_search_daily_pkey PRIMARY KEY (stat_date, keyword);


--
-- Name: sf_monthly_report sf_monthly_report_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sf_monthly_report
    ADD CONSTRAINT sf_monthly_report_pkey PRIMARY KEY (report_id);


--
-- Name: sf_monthly_report_staff sf_monthly_report_staff_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sf_monthly_report_staff
    ADD CONSTRAINT sf_monthly_report_staff_pkey PRIMARY KEY (staff_id);


--
-- Name: sf_nuclear_quality_plan_edit_record sf_nuclear_quality_plan_edit_record_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sf_nuclear_quality_plan_edit_record
    ADD CONSTRAINT sf_nuclear_quality_plan_edit_record_pkey PRIMARY KEY (record_id);


--
-- Name: sf_nuclear_quality_plan sf_nuclear_quality_plan_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sf_nuclear_quality_plan
    ADD CONSTRAINT sf_nuclear_quality_plan_pkey PRIMARY KEY (plan_id);


--
-- Name: sf_quality_monitor_release sf_quality_monitor_release_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sf_quality_monitor_release
    ADD CONSTRAINT sf_quality_monitor_release_pkey PRIMARY KEY (release_id);


--
-- Name: sf_rca_report sf_rca_report_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sf_rca_report
    ADD CONSTRAINT sf_rca_report_pkey PRIMARY KEY (report_id);


--
-- Name: sf_supervision_agreement sf_supervision_agreement_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sf_supervision_agreement
    ADD CONSTRAINT sf_supervision_agreement_pkey PRIMARY KEY (agreement_id);


--
-- Name: sf_supplier_witness_plan_log sf_supplier_witness_plan_log_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sf_supplier_witness_plan_log
    ADD CONSTRAINT sf_supplier_witness_plan_log_pkey PRIMARY KEY (log_id);


--
-- Name: sf_supplier_witness_plan sf_supplier_witness_plan_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sf_supplier_witness_plan
    ADD CONSTRAINT sf_supplier_witness_plan_pkey PRIMARY KEY (plan_id);


--
-- Name: sf_witness_notice sf_witness_notice_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sf_witness_notice
    ADD CONSTRAINT sf_witness_notice_pkey PRIMARY KEY (notice_id);


--
-- Name: sf_witness_point_template sf_witness_point_template_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sf_witness_point_template
    ADD CONSTRAINT sf_witness_point_template_pkey PRIMARY KEY (template_id);


--
-- Name: sf_work_area_staff sf_work_area_staff_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sf_work_area_staff
    ADD CONSTRAINT sf_work_area_staff_pkey PRIMARY KEY (config_id);


--
-- Name: sf_work_area_staff_user sf_work_area_staff_user_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sf_work_area_staff_user
    ADD CONSTRAINT sf_work_area_staff_user_pkey PRIMARY KEY (rel_id);


--
-- Name: sf_work_contact_attachment_receipt sf_work_contact_attachment_receipt_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sf_work_contact_attachment_receipt
    ADD CONSTRAINT sf_work_contact_attachment_receipt_pkey PRIMARY KEY (receipt_id);


--
-- Name: sf_work_contact_dqt_source sf_work_contact_dqt_source_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sf_work_contact_dqt_source
    ADD CONSTRAINT sf_work_contact_dqt_source_pkey PRIMARY KEY (relation_id);


--
-- Name: sf_work_contact sf_work_contact_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sf_work_contact
    ADD CONSTRAINT sf_work_contact_pkey PRIMARY KEY (contact_id);


--
-- Name: sys_workflow_config sys_workflow_config_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sys_workflow_config
    ADD CONSTRAINT sys_workflow_config_pkey PRIMARY KEY (config_id);


--
-- Name: sys_workflow_config_snapshot sys_workflow_config_snapshot_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sys_workflow_config_snapshot
    ADD CONSTRAINT sys_workflow_config_snapshot_pkey PRIMARY KEY (snapshot_id);


--
-- Name: sys_workflow_instance sys_workflow_instance_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sys_workflow_instance
    ADD CONSTRAINT sys_workflow_instance_pkey PRIMARY KEY (instance_id);


--
-- Name: sys_workflow_log sys_workflow_log_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sys_workflow_log
    ADD CONSTRAINT sys_workflow_log_pkey PRIMARY KEY (log_id);


--
-- Name: sys_workflow_message sys_workflow_message_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sys_workflow_message
    ADD CONSTRAINT sys_workflow_message_pkey PRIMARY KEY (message_id);


--
-- Name: sys_workflow_message_recipient sys_workflow_message_recipient_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sys_workflow_message_recipient
    ADD CONSTRAINT sys_workflow_message_recipient_pkey PRIMARY KEY (recipient_id);


--
-- Name: sys_workflow_task sys_workflow_task_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sys_workflow_task
    ADD CONSTRAINT sys_workflow_task_pkey PRIMARY KEY (task_id);


--
-- Name: idx_iwp_batch_active; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_iwp_batch_active ON public.sf_internal_witness_plan USING btree (batch_id, del_flag);


--
-- Name: idx_kb_witness_lookup; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_kb_witness_lookup ON public.sf_kb_document USING btree (del_flag, plan_process, witness_point, product_type);


--
-- Name: idx_nqp_edit_history; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_nqp_edit_history ON public.sf_nuclear_quality_plan_edit_record USING btree (plan_id, del_flag, record_id);


--
-- Name: idx_nqp_latest; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_nqp_latest ON public.sf_nuclear_quality_plan USING btree (del_flag, next_plan_id, plan_id);


--
-- Name: idx_process_name; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_process_name ON public.sf_dispatch_plan_detail USING btree (process_name);


--
-- Name: idx_qmr_project; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_qmr_project ON public.sf_quality_monitor_release USING btree (project_name);


--
-- Name: idx_qmr_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_qmr_status ON public.sf_quality_monitor_release USING btree (status);


--
-- Name: idx_qmr_supervision_agreement; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_qmr_supervision_agreement ON public.sf_quality_monitor_release USING btree (supervision_agreement_id) WHERE (((del_flag)::text = '0'::text) AND (supervision_agreement_id IS NOT NULL));


--
-- Name: idx_qmr_workflow_instance; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_qmr_workflow_instance ON public.sf_quality_monitor_release USING btree (workflow_instance_id);


--
-- Name: idx_rca_compile_date; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_rca_compile_date ON public.sf_rca_report USING btree (compile_date);


--
-- Name: idx_rca_compiler; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_rca_compiler ON public.sf_rca_report USING btree (compiler_user_id);


--
-- Name: idx_rca_project; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_rca_project ON public.sf_rca_report USING btree (project_name);


--
-- Name: idx_rca_source_plan; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_rca_source_plan ON public.sf_rca_report USING btree (source_plan_id);


--
-- Name: idx_rca_status_stage; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_rca_status_stage ON public.sf_rca_report USING btree (status, stage);


--
-- Name: idx_rca_work_contact; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_rca_work_contact ON public.sf_rca_report USING btree (work_contact_id);


--
-- Name: idx_rca_workflow_instance; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_rca_workflow_instance ON public.sf_rca_report USING btree (workflow_instance_id);


--
-- Name: idx_scp_import_latest; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_scp_import_latest ON public.sf_component_plan USING btree (imported_flag, create_time DESC, plan_id DESC);


--
-- Name: idx_sdp_cycle_title; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sdp_cycle_title ON public.sf_dispatch_plan USING btree (plan_cycle, meeting_title);


--
-- Name: idx_sdp_del_flag; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sdp_del_flag ON public.sf_dispatch_plan USING btree (del_flag);


--
-- Name: idx_sdp_import_latest; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sdp_import_latest ON public.sf_dispatch_plan USING btree (imported_flag, create_time DESC, plan_id DESC);


--
-- Name: idx_sdpd_del; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sdpd_del ON public.sf_dispatch_plan_detail USING btree (plan_id, del_flag);


--
-- Name: idx_sdpd_job; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sdpd_job ON public.sf_dispatch_plan_detail USING btree (job_no);


--
-- Name: idx_sf_component_plan_month; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_component_plan_month ON public.sf_component_plan USING btree (plan_month, del_flag);


--
-- Name: idx_sf_cp_del_flag; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_cp_del_flag ON public.sf_component_plan USING btree (del_flag);


--
-- Name: idx_sf_cpd_job; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_cpd_job ON public.sf_component_plan_detail USING btree (job_no);


--
-- Name: idx_sf_cpd_plan_del; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_cpd_plan_del ON public.sf_component_plan_detail USING btree (plan_id, del_flag);


--
-- Name: idx_sf_cpd_process_value; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_cpd_process_value ON public.sf_component_plan_detail USING btree (process_value);


--
-- Name: idx_sf_cpd_work_area; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_cpd_work_area ON public.sf_component_plan_detail USING btree (work_area);


--
-- Name: idx_sf_cqpc_list; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_cqpc_list ON public.sf_cnnc_quality_plan_change USING btree (del_flag, change_id);


--
-- Name: idx_sf_cqpc_search; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_cqpc_search ON public.sf_cnnc_quality_plan_change USING btree (change_no, quality_plan_no, status, del_flag);


--
-- Name: idx_sf_cqpc_source; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_cqpc_source ON public.sf_cnnc_quality_plan_change USING btree (source_plan_id, del_flag);


--
-- Name: idx_sf_cqpc_workflow; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_cqpc_workflow ON public.sf_cnnc_quality_plan_change USING btree (workflow_instance_id, del_flag);


--
-- Name: idx_sf_daa_package; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_daa_package ON public.sf_document_archive_attachment USING btree (package_id, del_flag, attachment_category, attachment_id);


--
-- Name: idx_sf_daa_point; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_daa_point ON public.sf_document_archive_attachment USING btree (point_id, del_flag, attachment_id);


--
-- Name: idx_sf_daa_uploaded; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_daa_uploaded ON public.sf_document_archive_attachment USING btree (del_flag, uploaded_time, attachment_id);


--
-- Name: idx_sf_daa_uploader; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_daa_uploader ON public.sf_document_archive_attachment USING btree (uploaded_by_id, del_flag, uploaded_time);


--
-- Name: idx_sf_dap_created; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_dap_created ON public.sf_document_archive_package USING btree (del_flag, create_time, package_id);


--
-- Name: idx_sf_dap_list; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_dap_list ON public.sf_document_archive_package USING btree (del_flag, project_type, equipment_type, create_time, package_id);


--
-- Name: idx_sf_dap_point_package; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_dap_point_package ON public.sf_document_archive_point USING btree (package_id, del_flag, sort_order, point_id);


--
-- Name: idx_sf_dap_point_source; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_dap_point_source ON public.sf_document_archive_point USING btree (internal_plan_id, del_flag, point_id);


--
-- Name: idx_sf_dap_point_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_dap_point_status ON public.sf_document_archive_point USING btree (package_id, del_flag, status, point_id);


--
-- Name: idx_sf_dap_project; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_dap_project ON public.sf_document_archive_package USING btree (del_flag, project_name, package_id);


--
-- Name: idx_sf_dap_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_dap_status ON public.sf_document_archive_package USING btree (del_flag, status, package_id);


--
-- Name: idx_sf_dict_data_id_status_sort; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_dict_data_id_status_sort ON public.sf_dict_data USING btree (dict_id, status, dict_sort, dict_code);


--
-- Name: idx_sf_dict_ref_menu; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_dict_ref_menu ON public.sf_dict_ref USING btree (menu_id);


--
-- Name: idx_sf_dict_type_type_status_menu; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_dict_type_type_status_menu ON public.sf_dict_type USING btree (dict_type, status, menu_id, dict_id);


--
-- Name: idx_sf_dispatch_plan_detail_process_value; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_dispatch_plan_detail_process_value ON public.sf_dispatch_plan_detail USING btree (process_value);


--
-- Name: idx_sf_dqt_upload_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_dqt_upload_status ON public.sf_dqt_upload_record USING btree (del_flag, process_status, upload_id);


--
-- Name: idx_sf_dqt_upload_uploader; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_dqt_upload_uploader ON public.sf_dqt_upload_record USING btree (uploader_user_id, process_status, del_flag);


--
-- Name: idx_sf_iwp_capacity; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_iwp_capacity ON public.sf_internal_witness_plan USING btree (del_flag, capacity_mw, plan_id);


--
-- Name: idx_sf_iwp_job; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_iwp_job ON public.sf_internal_witness_plan USING btree (del_flag, job_no);


--
-- Name: idx_sf_iwp_list; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_iwp_list ON public.sf_internal_witness_plan USING btree (del_flag, plan_status, source_type, planned_witness_date, plan_id);


--
-- Name: idx_sf_iwp_owner; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_iwp_owner ON public.sf_internal_witness_plan USING btree (owner_user_id, del_flag);


--
-- Name: idx_sf_iwp_source; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_iwp_source ON public.sf_internal_witness_plan USING btree (source_type, source_plan_id, source_detail_id);


--
-- Name: idx_sf_iwp_template; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_iwp_template ON public.sf_internal_witness_plan USING btree (template_id);


--
-- Name: idx_sf_iwp_template_relation_value; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_iwp_template_relation_value ON public.sf_internal_witness_plan USING btree (del_flag, work_area_value, component_name, plan_process_value, witness_point_value);


--
-- Name: idx_sf_iwp_workflow; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_iwp_workflow ON public.sf_internal_witness_plan USING btree (workflow_instance_id, del_flag);


--
-- Name: idx_sf_kb_access_attachment; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_kb_access_attachment ON public.sf_kb_attachment_access_audit USING btree (attachment_id, operate_time);


--
-- Name: idx_sf_kb_access_document; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_kb_access_document ON public.sf_kb_attachment_access_audit USING btree (document_id, operate_time);


--
-- Name: idx_sf_kb_access_operator; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_kb_access_operator ON public.sf_kb_attachment_access_audit USING btree (operator_id, operate_time);


--
-- Name: idx_sf_kb_attachment_current; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_kb_attachment_current ON public.sf_kb_attachment USING btree (document_id, bind_status, del_flag);


--
-- Name: idx_sf_kb_attachment_temp; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_kb_attachment_temp ON public.sf_kb_attachment USING btree (bind_status, del_flag, create_time);


--
-- Name: idx_sf_kb_attachment_uploader; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_kb_attachment_uploader ON public.sf_kb_attachment USING btree (uploaded_by_id, bind_status, del_flag);


--
-- Name: idx_sf_kb_document_hot; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_kb_document_hot ON public.sf_kb_document USING btree (del_flag, view_count, document_id);


--
-- Name: idx_sf_kb_document_product; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_kb_document_product ON public.sf_kb_document USING btree (product_type, del_flag);


--
-- Name: idx_sf_kb_document_publish; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_kb_document_publish ON public.sf_kb_document USING btree (del_flag, publish_date, document_id);


--
-- Name: idx_sf_kb_document_rca; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_kb_document_rca ON public.sf_kb_document USING btree (rca_report_id, del_flag);


--
-- Name: idx_sf_kb_document_type; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_kb_document_type ON public.sf_kb_document USING btree (document_type_value, del_flag);


--
-- Name: idx_sf_kb_document_updated; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_kb_document_updated ON public.sf_kb_document USING btree (del_flag, update_time, document_id);


--
-- Name: idx_sf_kb_revision_time; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_kb_revision_time ON public.sf_kb_document_revision USING btree (document_id, create_time);


--
-- Name: idx_sf_kb_tag_document; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_kb_tag_document ON public.sf_kb_document_tag USING btree (document_id, del_flag, tag_id);


--
-- Name: idx_sf_kb_tag_name; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_kb_tag_name ON public.sf_kb_document_tag USING btree (tag_name, del_flag, document_id);


--
-- Name: idx_sf_monthly_report_staff_report; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_monthly_report_staff_report ON public.sf_monthly_report_staff USING btree (report_id, del_flag);


--
-- Name: idx_sf_notice_internal_plan; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_notice_internal_plan ON public.sf_witness_notice USING btree (internal_plan_id, del_flag);


--
-- Name: idx_sf_notice_supplier_plan; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_notice_supplier_plan ON public.sf_witness_notice USING btree (supplier_plan_id, del_flag, status);


--
-- Name: idx_sf_nqp_list; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_nqp_list ON public.sf_nuclear_quality_plan USING btree (del_flag, plan_id);


--
-- Name: idx_sf_nqp_no; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_nqp_no ON public.sf_nuclear_quality_plan USING btree (plan_no);


--
-- Name: idx_sf_nqp_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_nqp_status ON public.sf_nuclear_quality_plan USING btree (status, del_flag);


--
-- Name: idx_sf_nqp_unique_lookup; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_nqp_unique_lookup ON public.sf_nuclear_quality_plan USING btree (project_name, plan_no, revision, del_flag);


--
-- Name: idx_sf_nqp_update; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_nqp_update ON public.sf_nuclear_quality_plan USING btree (update_time, plan_id);


--
-- Name: idx_sf_nqp_workflow_instance; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_nqp_workflow_instance ON public.sf_nuclear_quality_plan USING btree (workflow_instance_id, del_flag);


--
-- Name: idx_sf_sa_agreement_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_sa_agreement_status ON public.sf_supervision_agreement USING btree (agreement_status);


--
-- Name: idx_sf_sa_del_flag; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_sa_del_flag ON public.sf_supervision_agreement USING btree (del_flag);


--
-- Name: idx_sf_sa_project_name; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_sa_project_name ON public.sf_supervision_agreement USING btree (project_name);


--
-- Name: idx_sf_sa_supervisor_party; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_sa_supervisor_party ON public.sf_supervision_agreement USING btree (supervisor_party);


--
-- Name: idx_sf_swp_current_notice; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_swp_current_notice ON public.sf_supplier_witness_plan USING btree (current_notice_id);


--
-- Name: idx_sf_swp_job; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_swp_job ON public.sf_supplier_witness_plan USING btree (del_flag, job_no);


--
-- Name: idx_sf_swp_log_notice; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_swp_log_notice ON public.sf_supplier_witness_plan_log USING btree (notice_id);


--
-- Name: idx_sf_swp_log_plan; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_swp_log_plan ON public.sf_supplier_witness_plan_log USING btree (plan_id, log_id);


--
-- Name: idx_sf_swp_status_date; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_swp_status_date ON public.sf_supplier_witness_plan USING btree (del_flag, plan_status, planned_witness_date);


--
-- Name: idx_sf_swp_supplier; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_swp_supplier ON public.sf_supplier_witness_plan USING btree (del_flag, supplier_name);


--
-- Name: idx_sf_was_create_user_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_was_create_user_id ON public.sf_work_area_staff USING btree (create_user_id);


--
-- Name: idx_sf_witness_notice_internal_plan; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_witness_notice_internal_plan ON public.sf_witness_notice USING btree (internal_plan_id);


--
-- Name: idx_sf_witness_notice_job_component; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_witness_notice_job_component ON public.sf_witness_notice USING btree (job_no, component_name);


--
-- Name: idx_sf_witness_notice_list; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_witness_notice_list ON public.sf_witness_notice USING btree (del_flag, status, stage, notice_id);


--
-- Name: idx_sf_witness_notice_no; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_witness_notice_no ON public.sf_witness_notice USING btree (notice_no);


--
-- Name: idx_sf_witness_notice_workflow; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_witness_notice_workflow ON public.sf_witness_notice USING btree (workflow_instance_id);


--
-- Name: idx_sf_witness_point_template_plan_process; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_witness_point_template_plan_process ON public.sf_witness_point_template USING btree (plan_process_value);


--
-- Name: idx_sf_work_area_staff_sort; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_work_area_staff_sort ON public.sf_work_area_staff USING btree (sort_order, config_id);


--
-- Name: idx_sf_work_area_staff_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_work_area_staff_status ON public.sf_work_area_staff USING btree (status);


--
-- Name: idx_sf_work_contact_dqt_contact; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_work_contact_dqt_contact ON public.sf_work_contact_dqt_source USING btree (contact_id, del_flag);


--
-- Name: idx_sf_work_contact_dqt_upload; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_work_contact_dqt_upload ON public.sf_work_contact_dqt_source USING btree (upload_id, del_flag);


--
-- Name: idx_sf_work_contact_internal_plan; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_work_contact_internal_plan ON public.sf_work_contact USING btree (internal_plan_id, del_flag, contact_id);


--
-- Name: idx_sf_work_contact_list; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_work_contact_list ON public.sf_work_contact USING btree (del_flag, contact_id);


--
-- Name: idx_sf_work_contact_project; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_work_contact_project ON public.sf_work_contact USING btree (del_flag, contact_scope, job_no, project_name);


--
-- Name: idx_sf_wpt_create_user_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_wpt_create_user_id ON public.sf_witness_point_template USING btree (create_user_id);


--
-- Name: idx_sf_wpt_query; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_wpt_query ON public.sf_witness_point_template USING btree (product_type, work_area_value, component_name, witness_point_value, is_nuclear);


--
-- Name: idx_sf_wpt_relation_value; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_wpt_relation_value ON public.sf_witness_point_template USING btree (work_area_value, component_name, plan_process_value, witness_point_value);


--
-- Name: idx_sf_wpt_selector; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sf_wpt_selector ON public.sf_witness_point_template USING btree (work_area_value, component_name, plan_process_value, template_id);


--
-- Name: idx_sfdil_cycle_title; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sfdil_cycle_title ON public.sf_dispatch_import_log USING btree (plan_cycle, meeting_title);


--
-- Name: idx_sfdil_plan; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sfdil_plan ON public.sf_dispatch_import_log USING btree (plan_id);


--
-- Name: idx_sfdile_log; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sfdile_log ON public.sf_dispatch_import_log_error USING btree (log_id);


--
-- Name: idx_sys_workflow_config_form_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sys_workflow_config_form_status ON public.sys_workflow_config USING btree (form_type, status, del_flag);


--
-- Name: idx_sys_workflow_instance_assignee; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sys_workflow_instance_assignee ON public.sys_workflow_instance USING btree (current_assignee, instance_status);


--
-- Name: idx_sys_workflow_instance_flow; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sys_workflow_instance_flow ON public.sys_workflow_instance USING btree (flow_code, version);


--
-- Name: idx_sys_workflow_snapshot_config; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sys_workflow_snapshot_config ON public.sys_workflow_config_snapshot USING btree (config_id, snapshot_id);


--
-- Name: idx_sys_workflow_snapshot_flow; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sys_workflow_snapshot_flow ON public.sys_workflow_config_snapshot USING btree (flow_code, version);


--
-- Name: idx_sys_workflow_snapshot_form; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sys_workflow_snapshot_form ON public.sys_workflow_config_snapshot USING btree (form_type, snapshot_id, del_flag);


--
-- Name: idx_sys_workflow_task_assignee; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sys_workflow_task_assignee ON public.sys_workflow_task USING btree (assignee_user_id, task_status, instance_id);


--
-- Name: idx_sys_workflow_task_instance; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sys_workflow_task_instance ON public.sys_workflow_task USING btree (instance_id, node_round, task_id);


--
-- Name: idx_wf_message_business_time; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_wf_message_business_time ON public.sys_workflow_message USING btree (form_key, business_id, create_time);


--
-- Name: idx_wf_message_instance_time; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_wf_message_instance_time ON public.sys_workflow_message USING btree (instance_id, create_time, message_id);


--
-- Name: idx_wf_message_recipient_handle; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_wf_message_recipient_handle ON public.sys_workflow_message_recipient USING btree (recipient_user_id, handle_status, notify_time DESC, recipient_id DESC) WHERE ((del_flag)::text = '0'::text);


--
-- Name: idx_wf_message_recipient_instance; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_wf_message_recipient_instance ON public.sys_workflow_message_recipient USING btree (instance_id, recipient_user_id, notify_time);


--
-- Name: idx_wf_message_recipient_notify; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_wf_message_recipient_notify ON public.sys_workflow_message_recipient USING btree (notify_time, recipient_id);


--
-- Name: idx_wf_message_recipient_unread; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_wf_message_recipient_unread ON public.sys_workflow_message_recipient USING btree (recipient_user_id, read_status, notify_time);


--
-- Name: idx_wf_message_recipient_user_time; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_wf_message_recipient_user_time ON public.sys_workflow_message_recipient USING btree (recipient_user_id, del_flag, notify_time, recipient_id);


--
-- Name: idx_wf_message_root_time; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_wf_message_root_time ON public.sys_workflow_message USING btree (root_message_id, create_time, message_id);


--
-- Name: idx_wf_message_sender_time; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_wf_message_sender_time ON public.sys_workflow_message USING btree (sender_user_id, create_time);


--
-- Name: idx_wn_batch_active; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_wn_batch_active ON public.sf_witness_notice USING btree (batch_id, del_flag);


--
-- Name: idx_wn_internal_latest_audit; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_wn_internal_latest_audit ON public.sf_witness_notice USING btree (internal_plan_id, notice_id DESC) WHERE (((del_flag)::text = '0'::text) AND (supplier_plan_id IS NULL));


--
-- Name: idx_work_contact_attachment_receipt_file; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_work_contact_attachment_receipt_file ON public.sf_work_contact_attachment_receipt USING btree ("left"((file_name)::text, 191));


--
-- Name: idx_work_contact_attachment_receipt_owner; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_work_contact_attachment_receipt_owner ON public.sf_work_contact_attachment_receipt USING btree (uploader_user_id, del_flag);


--
-- Name: idx_workflow_log_business; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_workflow_log_business ON public.sys_workflow_log USING btree (form_key, business_id, operate_time);


--
-- Name: idx_workflow_log_business_no; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_workflow_log_business_no ON public.sys_workflow_log USING btree (business_no, operate_time);


--
-- Name: idx_workflow_log_flow; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_workflow_log_flow ON public.sys_workflow_log USING btree (flow_code, operate_time);


--
-- Name: idx_workflow_log_instance; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_workflow_log_instance ON public.sys_workflow_log USING btree (instance_id, operate_time, log_id);


--
-- Name: idx_workflow_log_operator; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_workflow_log_operator ON public.sys_workflow_log USING btree (operator_user_id, operate_time);


--
-- Name: idx_workflow_task_mail_scan; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_workflow_task_mail_scan ON public.sys_workflow_task USING btree (notify_status, task_status, del_flag, notify_time, task_id);


--
-- Name: idx_workflow_task_notice; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_workflow_task_notice ON public.sys_workflow_task USING btree (assignee_user_id, task_status, read_status, notify_time);


--
-- Name: idx_workflow_task_notify_due; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_workflow_task_notify_due ON public.sys_workflow_task USING btree (notify_status, task_status, notify_time, task_id);


--
-- Name: idx_workflow_task_refresh_due; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_workflow_task_refresh_due ON public.sys_workflow_task USING btree (notify_status, task_status, record_type, del_flag, due_time, task_id);


--
-- Name: idx_workflow_task_refresh_due_soon; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_workflow_task_refresh_due_soon ON public.sys_workflow_task USING btree (notify_status, task_status, record_type, del_flag, due_soon_time, due_time, task_id);


--
-- Name: idx_workflow_task_summary_due; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_workflow_task_summary_due ON public.sys_workflow_task USING btree (assignee_user_id, record_type, del_flag, task_status, due_time);


--
-- Name: idx_workflow_task_summary_form_done; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_workflow_task_summary_form_done ON public.sys_workflow_task USING btree (assignee_user_id, record_type, del_flag, task_status, form_key, operate_time);


--
-- Name: idx_workflow_task_summary_form_notify; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_workflow_task_summary_form_notify ON public.sys_workflow_task USING btree (assignee_user_id, record_type, del_flag, task_status, form_key, notify_time);


--
-- Name: idx_workflow_task_user_deadline; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_workflow_task_user_deadline ON public.sys_workflow_task USING btree (assignee_user_id, record_type, del_flag, task_status, notify_status, deadline_remind_stage, due_soon_time, due_time, task_id);


--
-- Name: idx_workflow_task_user_done; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_workflow_task_user_done ON public.sys_workflow_task USING btree (assignee_user_id, record_type, del_flag, task_status, operate_time, task_id);


--
-- Name: idx_workflow_task_user_instance; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_workflow_task_user_instance ON public.sys_workflow_task USING btree (assignee_user_id, del_flag, record_type, instance_id, node_round, task_status);


--
-- Name: idx_workflow_task_user_notice; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_workflow_task_user_notice ON public.sys_workflow_task USING btree (assignee_user_id, record_type, del_flag, task_status, notify_time, task_id);


--
-- Name: uk_nqp_next; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_nqp_next ON public.sf_nuclear_quality_plan USING btree (next_plan_id);


--
-- Name: uk_nqp_previous; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_nqp_previous ON public.sf_nuclear_quality_plan USING btree (previous_plan_id);


--
-- Name: uk_nqp_revision; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_nqp_revision ON public.sf_nuclear_quality_plan USING btree (version_root_id, revision);


--
-- Name: uk_quality_monitor_release_no; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_quality_monitor_release_no ON public.sf_quality_monitor_release USING btree (release_no, del_flag);


--
-- Name: uk_rca_report_no; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_rca_report_no ON public.sf_rca_report USING btree (report_no, del_flag);


--
-- Name: uk_sf_cpd_unique; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_sf_cpd_unique ON public.sf_component_plan_detail USING btree (plan_id, job_no, ref_drawing_no, component_name, process_name, start_date, work_area, del_flag);


--
-- Name: uk_sf_cqpc_change_no; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_sf_cqpc_change_no ON public.sf_cnnc_quality_plan_change USING btree (change_no, del_flag);


--
-- Name: uk_sf_daa_storage; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_sf_daa_storage ON public.sf_document_archive_attachment USING btree (storage_name, del_flag);


--
-- Name: uk_sf_dap_internal_plan; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_sf_dap_internal_plan ON public.sf_document_archive_package USING btree (internal_plan_id, del_flag);


--
-- Name: uk_sf_dap_job; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_sf_dap_job ON public.sf_document_archive_package USING btree (job_no, del_flag);


--
-- Name: uk_sf_dict_data_type_value; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_sf_dict_data_type_value ON public.sf_dict_data USING btree (dict_id, dict_value);


--
-- Name: uk_sf_dict_ref_type_menu; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_sf_dict_ref_type_menu ON public.sf_dict_ref USING btree (dict_id, menu_id);


--
-- Name: uk_sf_dict_type_type; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_sf_dict_type_type ON public.sf_dict_type USING btree (dict_type, del_flag);


--
-- Name: uk_sf_iwp_active_key; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_sf_iwp_active_key ON public.sf_internal_witness_plan USING btree (active_key);


--
-- Name: uk_sf_kb_attachment_storage; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_sf_kb_attachment_storage ON public.sf_kb_attachment USING btree (storage_name);


--
-- Name: uk_sf_kb_document_no; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_sf_kb_document_no ON public.sf_kb_document USING btree (document_no, del_flag);


--
-- Name: uk_sf_kb_revision_document_no; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_sf_kb_revision_document_no ON public.sf_kb_document_revision USING btree (document_id, revision_no);


--
-- Name: uk_sf_monthly_report_period; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_sf_monthly_report_period ON public.sf_monthly_report USING btree (report_year, report_month, del_flag);


--
-- Name: uk_sf_sa_job_del_flag; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_sf_sa_job_del_flag ON public.sf_supervision_agreement USING btree (factory_job_no_capacity, del_flag);


--
-- Name: uk_sf_swp_active_key; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_sf_swp_active_key ON public.sf_supplier_witness_plan USING btree (active_key);


--
-- Name: uk_sf_witness_notice_active_key; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_sf_witness_notice_active_key ON public.sf_witness_notice USING btree (active_key);


--
-- Name: uk_sf_work_area_staff_area; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_sf_work_area_staff_area ON public.sf_work_area_staff USING btree (work_area, del_flag);


--
-- Name: uk_sf_work_area_staff_user; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_sf_work_area_staff_user ON public.sf_work_area_staff_user USING btree (config_id, user_id);


--
-- Name: uk_sf_work_contact_dqt_active_upload; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_sf_work_contact_dqt_active_upload ON public.sf_work_contact_dqt_source USING btree (active_upload_id);


--
-- Name: uk_sf_work_contact_no; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_sf_work_contact_no ON public.sf_work_contact USING btree (contact_no, del_flag);


--
-- Name: uk_sf_wpt_match; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_sf_wpt_match ON public.sf_witness_point_template USING btree (product_type, is_nuclear, work_area_value, component_name, witness_point_value, plan_process_value, del_flag);


--
-- Name: uk_sys_workflow_config_flow_code; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_sys_workflow_config_flow_code ON public.sys_workflow_config USING btree (flow_code, del_flag);


--
-- Name: uk_sys_workflow_instance_business; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_sys_workflow_instance_business ON public.sys_workflow_instance USING btree (form_key, business_id, del_flag);


--
-- Name: uk_sys_workflow_task_user; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_sys_workflow_task_user ON public.sys_workflow_task USING btree (instance_id, node_round, record_type, assignee_user_id, notice_kind);


--
-- Name: uk_wf_message_recipient_user; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_wf_message_recipient_user ON public.sys_workflow_message_recipient USING btree (message_id, recipient_user_id);


--
-- Name: uk_wn_batch_plan_active; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_wn_batch_plan_active ON public.sf_witness_notice USING btree (batch_id, internal_plan_id, del_flag);


--
-- Name: sf_document_archive_attachment aa_sfjz_timestamp_sf_document_archive_attachment; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER aa_sfjz_timestamp_sf_document_archive_attachment BEFORE UPDATE ON public.sf_document_archive_attachment FOR EACH STATEMENT EXECUTE FUNCTION public.sfjz_timestamp_assignment('0');


--
-- Name: sf_document_archive_package aa_sfjz_timestamp_sf_document_archive_package; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER aa_sfjz_timestamp_sf_document_archive_package BEFORE UPDATE ON public.sf_document_archive_package FOR EACH STATEMENT EXECUTE FUNCTION public.sfjz_timestamp_assignment('0');


--
-- Name: sf_document_archive_point aa_sfjz_timestamp_sf_document_archive_point; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER aa_sfjz_timestamp_sf_document_archive_point BEFORE UPDATE ON public.sf_document_archive_point FOR EACH STATEMENT EXECUTE FUNCTION public.sfjz_timestamp_assignment('0');


--
-- Name: sf_document_archive_attachment ab_sfjz_timestamp_sf_document_archive_attachment; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER ab_sfjz_timestamp_sf_document_archive_attachment BEFORE UPDATE OF update_time ON public.sf_document_archive_attachment FOR EACH STATEMENT EXECUTE FUNCTION public.sfjz_timestamp_assignment('1');


--
-- Name: sf_document_archive_package ab_sfjz_timestamp_sf_document_archive_package; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER ab_sfjz_timestamp_sf_document_archive_package BEFORE UPDATE OF update_time ON public.sf_document_archive_package FOR EACH STATEMENT EXECUTE FUNCTION public.sfjz_timestamp_assignment('1');


--
-- Name: sf_document_archive_point ab_sfjz_timestamp_sf_document_archive_point; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER ab_sfjz_timestamp_sf_document_archive_point BEFORE UPDATE OF update_time ON public.sf_document_archive_point FOR EACH STATEMENT EXECUTE FUNCTION public.sfjz_timestamp_assignment('1');


--
-- Name: sf_cnnc_quality_plan_change trg_audit_sf_cnnc_quality_plan_change_bi; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_cnnc_quality_plan_change_bi BEFORE INSERT ON public.sf_cnnc_quality_plan_change FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('1', '1', '0');


--
-- Name: sf_cnnc_quality_plan_change trg_audit_sf_cnnc_quality_plan_change_bu; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_cnnc_quality_plan_change_bu BEFORE UPDATE ON public.sf_cnnc_quality_plan_change FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('0', '0', '1');


--
-- Name: sf_component_plan trg_audit_sf_component_plan_bi; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_component_plan_bi BEFORE INSERT ON public.sf_component_plan FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('1', '1', '0');


--
-- Name: sf_component_plan trg_audit_sf_component_plan_bu; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_component_plan_bu BEFORE UPDATE ON public.sf_component_plan FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('0', '0', '1');


--
-- Name: sf_component_plan_detail trg_audit_sf_component_plan_detail_bi; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_component_plan_detail_bi BEFORE INSERT ON public.sf_component_plan_detail FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('1', '1', '0');


--
-- Name: sf_component_plan_detail trg_audit_sf_component_plan_detail_bu; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_component_plan_detail_bu BEFORE UPDATE ON public.sf_component_plan_detail FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('0', '0', '1');


--
-- Name: sf_dict_data trg_audit_sf_dict_data_bi; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_dict_data_bi BEFORE INSERT ON public.sf_dict_data FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('1', '1', '0');


--
-- Name: sf_dict_data trg_audit_sf_dict_data_bu; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_dict_data_bu BEFORE UPDATE ON public.sf_dict_data FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('0', '0', '1');


--
-- Name: sf_dict_ref trg_audit_sf_dict_ref_bi; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_dict_ref_bi BEFORE INSERT ON public.sf_dict_ref FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('1', '0', '0');


--
-- Name: sf_dict_ref trg_audit_sf_dict_ref_bu; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_dict_ref_bu BEFORE UPDATE ON public.sf_dict_ref FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('0', '0', '0');


--
-- Name: sf_dict_type trg_audit_sf_dict_type_bi; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_dict_type_bi BEFORE INSERT ON public.sf_dict_type FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('1', '1', '0');


--
-- Name: sf_dict_type trg_audit_sf_dict_type_bu; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_dict_type_bu BEFORE UPDATE ON public.sf_dict_type FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('0', '0', '1');


--
-- Name: sf_dispatch_plan trg_audit_sf_dispatch_plan_bi; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_dispatch_plan_bi BEFORE INSERT ON public.sf_dispatch_plan FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('1', '1', '0');


--
-- Name: sf_dispatch_plan trg_audit_sf_dispatch_plan_bu; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_dispatch_plan_bu BEFORE UPDATE ON public.sf_dispatch_plan FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('0', '0', '1');


--
-- Name: sf_dispatch_plan_detail trg_audit_sf_dispatch_plan_detail_bi; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_dispatch_plan_detail_bi BEFORE INSERT ON public.sf_dispatch_plan_detail FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('1', '1', '0');


--
-- Name: sf_dispatch_plan_detail trg_audit_sf_dispatch_plan_detail_bu; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_dispatch_plan_detail_bu BEFORE UPDATE ON public.sf_dispatch_plan_detail FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('0', '0', '1');


--
-- Name: sf_document_archive_attachment trg_audit_sf_document_archive_attachment_bi; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_document_archive_attachment_bi BEFORE INSERT ON public.sf_document_archive_attachment FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('1', '1', '0');


--
-- Name: sf_document_archive_attachment trg_audit_sf_document_archive_attachment_bu; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_document_archive_attachment_bu BEFORE UPDATE ON public.sf_document_archive_attachment FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('0', '0', '1');


--
-- Name: sf_document_archive_package trg_audit_sf_document_archive_package_bi; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_document_archive_package_bi BEFORE INSERT ON public.sf_document_archive_package FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('1', '1', '0');


--
-- Name: sf_document_archive_package trg_audit_sf_document_archive_package_bu; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_document_archive_package_bu BEFORE UPDATE ON public.sf_document_archive_package FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('0', '0', '1');


--
-- Name: sf_document_archive_point trg_audit_sf_document_archive_point_bi; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_document_archive_point_bi BEFORE INSERT ON public.sf_document_archive_point FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('1', '1', '0');


--
-- Name: sf_document_archive_point trg_audit_sf_document_archive_point_bu; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_document_archive_point_bu BEFORE UPDATE ON public.sf_document_archive_point FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('0', '0', '1');


--
-- Name: sf_dqt_upload_record trg_audit_sf_dqt_upload_record_bi; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_dqt_upload_record_bi BEFORE INSERT ON public.sf_dqt_upload_record FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('1', '1', '0');


--
-- Name: sf_dqt_upload_record trg_audit_sf_dqt_upload_record_bu; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_dqt_upload_record_bu BEFORE UPDATE ON public.sf_dqt_upload_record FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('0', '0', '1');


--
-- Name: sf_internal_witness_plan trg_audit_sf_internal_witness_plan_bi; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_internal_witness_plan_bi BEFORE INSERT ON public.sf_internal_witness_plan FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('1', '1', '0');


--
-- Name: sf_internal_witness_plan trg_audit_sf_internal_witness_plan_bu; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_internal_witness_plan_bu BEFORE UPDATE ON public.sf_internal_witness_plan FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('0', '0', '1');


--
-- Name: sf_kb_attachment trg_audit_sf_kb_attachment_bi; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_kb_attachment_bi BEFORE INSERT ON public.sf_kb_attachment FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('1', '1', '0');


--
-- Name: sf_kb_attachment trg_audit_sf_kb_attachment_bu; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_kb_attachment_bu BEFORE UPDATE ON public.sf_kb_attachment FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('0', '0', '1');


--
-- Name: sf_kb_document trg_audit_sf_kb_document_bi; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_kb_document_bi BEFORE INSERT ON public.sf_kb_document FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('1', '1', '0');


--
-- Name: sf_kb_document trg_audit_sf_kb_document_bu; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_kb_document_bu BEFORE UPDATE ON public.sf_kb_document FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('0', '0', '1');


--
-- Name: sf_kb_document_revision trg_audit_sf_kb_document_revision_bi; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_kb_document_revision_bi BEFORE INSERT ON public.sf_kb_document_revision FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('1', '0', '0');


--
-- Name: sf_kb_document_revision trg_audit_sf_kb_document_revision_bu; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_kb_document_revision_bu BEFORE UPDATE ON public.sf_kb_document_revision FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('0', '0', '0');


--
-- Name: sf_kb_document_tag trg_audit_sf_kb_document_tag_bi; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_kb_document_tag_bi BEFORE INSERT ON public.sf_kb_document_tag FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('1', '1', '0');


--
-- Name: sf_kb_document_tag trg_audit_sf_kb_document_tag_bu; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_kb_document_tag_bu BEFORE UPDATE ON public.sf_kb_document_tag FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('0', '0', '1');


--
-- Name: sf_nuclear_quality_plan trg_audit_sf_nuclear_quality_plan_bi; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_nuclear_quality_plan_bi BEFORE INSERT ON public.sf_nuclear_quality_plan FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('1', '1', '0');


--
-- Name: sf_nuclear_quality_plan trg_audit_sf_nuclear_quality_plan_bu; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_nuclear_quality_plan_bu BEFORE UPDATE ON public.sf_nuclear_quality_plan FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('0', '0', '1');


--
-- Name: sf_quality_monitor_release trg_audit_sf_quality_monitor_release_bi; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_quality_monitor_release_bi BEFORE INSERT ON public.sf_quality_monitor_release FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('1', '1', '0');


--
-- Name: sf_quality_monitor_release trg_audit_sf_quality_monitor_release_bu; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_quality_monitor_release_bu BEFORE UPDATE ON public.sf_quality_monitor_release FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('0', '0', '1');


--
-- Name: sf_rca_report trg_audit_sf_rca_report_bi; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_rca_report_bi BEFORE INSERT ON public.sf_rca_report FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('1', '1', '0');


--
-- Name: sf_rca_report trg_audit_sf_rca_report_bu; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_rca_report_bu BEFORE UPDATE ON public.sf_rca_report FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('0', '0', '1');


--
-- Name: sf_supervision_agreement trg_audit_sf_supervision_agreement_bi; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_supervision_agreement_bi BEFORE INSERT ON public.sf_supervision_agreement FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('1', '1', '0');


--
-- Name: sf_supervision_agreement trg_audit_sf_supervision_agreement_bu; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_supervision_agreement_bu BEFORE UPDATE ON public.sf_supervision_agreement FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('0', '0', '1');


--
-- Name: sf_supplier_witness_plan trg_audit_sf_supplier_witness_plan_bi; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_supplier_witness_plan_bi BEFORE INSERT ON public.sf_supplier_witness_plan FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('1', '1', '0');


--
-- Name: sf_supplier_witness_plan trg_audit_sf_supplier_witness_plan_bu; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_supplier_witness_plan_bu BEFORE UPDATE ON public.sf_supplier_witness_plan FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('0', '0', '1');


--
-- Name: sf_witness_notice trg_audit_sf_witness_notice_bi; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_witness_notice_bi BEFORE INSERT ON public.sf_witness_notice FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('1', '1', '0');


--
-- Name: sf_witness_notice trg_audit_sf_witness_notice_bu; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_witness_notice_bu BEFORE UPDATE ON public.sf_witness_notice FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('0', '0', '1');


--
-- Name: sf_witness_point_template trg_audit_sf_witness_point_template_bi; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_witness_point_template_bi BEFORE INSERT ON public.sf_witness_point_template FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('1', '1', '0');


--
-- Name: sf_witness_point_template trg_audit_sf_witness_point_template_bu; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_witness_point_template_bu BEFORE UPDATE ON public.sf_witness_point_template FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('0', '0', '1');


--
-- Name: sf_work_area_staff trg_audit_sf_work_area_staff_bi; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_work_area_staff_bi BEFORE INSERT ON public.sf_work_area_staff FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('1', '1', '0');


--
-- Name: sf_work_area_staff trg_audit_sf_work_area_staff_bu; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_work_area_staff_bu BEFORE UPDATE ON public.sf_work_area_staff FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('0', '0', '1');


--
-- Name: sf_work_contact_attachment_receipt trg_audit_sf_work_contact_attachment_receipt_bi; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_work_contact_attachment_receipt_bi BEFORE INSERT ON public.sf_work_contact_attachment_receipt FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('1', '0', '0');


--
-- Name: sf_work_contact_attachment_receipt trg_audit_sf_work_contact_attachment_receipt_bu; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_work_contact_attachment_receipt_bu BEFORE UPDATE ON public.sf_work_contact_attachment_receipt FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('0', '0', '0');


--
-- Name: sf_work_contact trg_audit_sf_work_contact_bi; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_work_contact_bi BEFORE INSERT ON public.sf_work_contact FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('1', '1', '0');


--
-- Name: sf_work_contact trg_audit_sf_work_contact_bu; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_work_contact_bu BEFORE UPDATE ON public.sf_work_contact FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('0', '0', '1');


--
-- Name: sf_work_contact_dqt_source trg_audit_sf_work_contact_dqt_source_bi; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_work_contact_dqt_source_bi BEFORE INSERT ON public.sf_work_contact_dqt_source FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('1', '1', '0');


--
-- Name: sf_work_contact_dqt_source trg_audit_sf_work_contact_dqt_source_bu; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sf_work_contact_dqt_source_bu BEFORE UPDATE ON public.sf_work_contact_dqt_source FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('0', '0', '1');


--
-- Name: sys_workflow_config trg_audit_sys_workflow_config_bi; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sys_workflow_config_bi BEFORE INSERT ON public.sys_workflow_config FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('1', '1', '0');


--
-- Name: sys_workflow_config trg_audit_sys_workflow_config_bu; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sys_workflow_config_bu BEFORE UPDATE ON public.sys_workflow_config FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('0', '0', '1');


--
-- Name: sys_workflow_config_snapshot trg_audit_sys_workflow_config_snapshot_bi; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sys_workflow_config_snapshot_bi BEFORE INSERT ON public.sys_workflow_config_snapshot FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('1', '0', '0');


--
-- Name: sys_workflow_config_snapshot trg_audit_sys_workflow_config_snapshot_bu; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sys_workflow_config_snapshot_bu BEFORE UPDATE ON public.sys_workflow_config_snapshot FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('0', '0', '0');


--
-- Name: sys_workflow_instance trg_audit_sys_workflow_instance_bi; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sys_workflow_instance_bi BEFORE INSERT ON public.sys_workflow_instance FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('1', '1', '0');


--
-- Name: sys_workflow_instance trg_audit_sys_workflow_instance_bu; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sys_workflow_instance_bu BEFORE UPDATE ON public.sys_workflow_instance FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('0', '0', '1');


--
-- Name: sys_workflow_message trg_audit_sys_workflow_message_bi; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sys_workflow_message_bi BEFORE INSERT ON public.sys_workflow_message FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('1', '0', '0');


--
-- Name: sys_workflow_message trg_audit_sys_workflow_message_bu; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sys_workflow_message_bu BEFORE UPDATE ON public.sys_workflow_message FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('0', '0', '0');


--
-- Name: sys_workflow_task trg_audit_sys_workflow_task_bi; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sys_workflow_task_bi BEFORE INSERT ON public.sys_workflow_task FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('0', '1', '0');


--
-- Name: sys_workflow_task trg_audit_sys_workflow_task_bu; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_audit_sys_workflow_task_bu BEFORE UPDATE ON public.sys_workflow_task FOR EACH ROW EXECUTE FUNCTION public.sfjz_audit_stamp('0', '0', '1');


--
-- Name: sys_workflow_task trg_workflow_task_notification_insert; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_workflow_task_notification_insert AFTER INSERT ON public.sys_workflow_task FOR EACH ROW EXECUTE FUNCTION public.sfjz_task_notification_version();


--
-- Name: sys_workflow_task trg_workflow_task_notification_update; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_workflow_task_notification_update AFTER UPDATE ON public.sys_workflow_task FOR EACH ROW EXECUTE FUNCTION public.sfjz_task_notification_version();


--
-- Name: sf_document_archive_attachment zz_sfjz_touch_sf_document_archive_attachment; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER zz_sfjz_touch_sf_document_archive_attachment BEFORE UPDATE ON public.sf_document_archive_attachment FOR EACH ROW EXECUTE FUNCTION public.sfjz_touch_timestamp('second');


--
-- Name: sf_document_archive_package zz_sfjz_touch_sf_document_archive_package; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER zz_sfjz_touch_sf_document_archive_package BEFORE UPDATE ON public.sf_document_archive_package FOR EACH ROW EXECUTE FUNCTION public.sfjz_touch_timestamp('second');


--
-- Name: sf_document_archive_point zz_sfjz_touch_sf_document_archive_point; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER zz_sfjz_touch_sf_document_archive_point BEFORE UPDATE ON public.sf_document_archive_point FOR EACH ROW EXECUTE FUNCTION public.sfjz_touch_timestamp('second');


--
-- PostgreSQL database dump complete
--




-- 新表不沿用来源库授权；恢复线上原授权，新出现的表按既有应用角色赋予 CRUD/序列权限。
-- 后续结构汇总：基线表及触发器恢复后执行，仍在最外层同一个重置事务内。
-- BEGIN followup_schema_20261109
-- 来源：sfjz_witness_notice_reissue_pg_20261109.sql（含归档附件来源升级）。
-- search_path 首项为 pg_catalog，所有新建函数和业务表必须显式指定 public。
ALTER TABLE public.sf_witness_notice ADD COLUMN IF NOT EXISTS revision_root_id bigint;
ALTER TABLE public.sf_witness_notice ADD COLUMN IF NOT EXISTS previous_notice_id bigint;
ALTER TABLE public.sf_witness_notice ADD COLUMN IF NOT EXISTS revision_no integer NOT NULL DEFAULT 1;
UPDATE public.sf_witness_notice SET revision_root_id = notice_id WHERE revision_root_id IS NULL;
ALTER TABLE public.sf_witness_notice ALTER COLUMN revision_root_id SET NOT NULL;
COMMENT ON COLUMN public.sf_witness_notice.revision_root_id IS '重发版本链首张通知ID；首版为自身ID';
COMMENT ON COLUMN public.sf_witness_notice.previous_notice_id IS '上一版本通知ID，首版为空';
COMMENT ON COLUMN public.sf_witness_notice.revision_no IS '业务重发版本号，从1递增，与保存版本version独立';
CREATE OR REPLACE FUNCTION public.sf_witness_notice_init_revision() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    NEW.revision_root_id := coalesce(NEW.revision_root_id, NEW.notice_id);
    RETURN NEW;
END $$;
DROP TRIGGER IF EXISTS trg_wn_init_revision ON public.sf_witness_notice;
CREATE TRIGGER trg_wn_init_revision BEFORE INSERT ON public.sf_witness_notice
    FOR EACH ROW EXECUTE FUNCTION public.sf_witness_notice_init_revision();
CREATE UNIQUE INDEX IF NOT EXISTS uk_wn_revision ON public.sf_witness_notice (revision_root_id, revision_no);
CREATE INDEX IF NOT EXISTS idx_wn_current_revision ON public.sf_witness_notice (revision_root_id, revision_no DESC) WHERE del_flag = '0';
CREATE UNIQUE INDEX IF NOT EXISTS uk_wn_previous_active ON public.sf_witness_notice (previous_notice_id)
    WHERE previous_notice_id IS NOT NULL AND del_flag = '0';
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid = 'public.sf_witness_notice'::regclass AND conname = 'ck_wn_revision_no') THEN
        ALTER TABLE public.sf_witness_notice ADD CONSTRAINT ck_wn_revision_no CHECK (revision_no > 0);
    END IF;
END $$;
COMMENT ON COLUMN public.sf_witness_notice.status IS '状态：0草稿、1处理中、2已关闭、3已终止、4不合格结束';
COMMENT ON COLUMN public.sf_internal_witness_plan.plan_status IS '状态：0待下达、1旧确认、2待发通知单、3待执行、4执行中、5见证通知已完成、6旧取消、7手工关闭、8见证不合格请重发通知单';
COMMENT ON COLUMN public.sf_supplier_witness_plan.plan_status IS '状态：0旧待下达、1旧确认、2待发通知单、3待执行、4执行中、5执行完毕、6见证不合格请重发通知单';
ALTER TABLE public.sf_document_archive_attachment
    ADD COLUMN IF NOT EXISTS source_storage_name varchar(255) COLLATE "C" DEFAULT NULL;
COMMENT ON COLUMN public.sf_document_archive_attachment.source_storage_name
    IS '来源厂内见证计划附件资源路径（规范化/profile/路径）；历史及手工归档附件为空，后端维护';
CREATE UNIQUE INDEX IF NOT EXISTS uk_sf_daa_point_source_active
    ON public.sf_document_archive_attachment (point_id, source_storage_name)
    WHERE del_flag = '0' AND source_storage_name IS NOT NULL;
-- 来源：sfjz_work_contact_task_attachment_upgrade.sql。不拼接专项回滚及只读核验脚本。
ALTER TABLE public.sys_workflow_task ADD COLUMN IF NOT EXISTS attachment_json text DEFAULT NULL;
COMMENT ON COLUMN public.sys_workflow_task.attachment_json IS '本次任务办理附件元数据JSON';
-- END followup_schema_20261109

-- 恢复重建表的原所有者与授权，包含上述新字段所属表。
CREATE FUNCTION pg_temp.reset_restore_acl(target oid,kind text,owner_name name,wanted jsonb)
RETURNS void LANGUAGE plpgsql AS $fn$
DECLARE grant_row jsonb; remaining jsonb; pending jsonb; before_count integer; grantee text; char_kind "char";
BEGIN
    char_kind := CASE WHEN kind='TABLE' THEN 'r'::"char" ELSE 'S'::"char" END;
    EXECUTE format('ALTER %s %s OWNER TO %I',kind,target::regclass,owner_name);
    -- 新对象可能继承目标库 ALTER DEFAULT PRIVILEGES，必须清除后恢复捕获到的真实授权。
    FOR grant_row IN SELECT * FROM jsonb_array_elements(pg_temp.reset_acl(target,char_kind)) LOOP
        grantee := CASE WHEN grant_row->>'grantee'='PUBLIC' THEN 'PUBLIC' ELSE quote_ident(grant_row->>'grantee') END;
        EXECUTE format('REVOKE ALL PRIVILEGES ON %s %s FROM %s',kind,target::regclass,grantee);
    END LOOP;
    remaining := wanted;
    -- 按授权依赖重放，保留 grantor 与 WITH GRANT OPTION，不把转授权都归到执行账号。
    WHILE jsonb_array_length(remaining)>0 LOOP
        before_count := jsonb_array_length(remaining); pending := '[]'::jsonb;
        FOR grant_row IN SELECT * FROM jsonb_array_elements(remaining) LOOP
            IF (kind='TABLE' AND NOT has_table_privilege(grant_row->>'grantor',target,(grant_row->>'privilege') || ' WITH GRANT OPTION'))
               OR (kind='SEQUENCE' AND NOT has_sequence_privilege(grant_row->>'grantor',target,(grant_row->>'privilege') || ' WITH GRANT OPTION')) THEN
                pending := pending || jsonb_build_array(grant_row); CONTINUE;
            END IF;
            grantee := CASE WHEN grant_row->>'grantee'='PUBLIC' THEN 'PUBLIC' ELSE quote_ident(grant_row->>'grantee') END;
            EXECUTE format('SET LOCAL ROLE %I',grant_row->>'grantor');
            EXECUTE format('GRANT %s ON %s %s TO %s%s',grant_row->>'privilege',kind,target::regclass,grantee,
                           CASE WHEN (grant_row->>'grantable')::boolean THEN ' WITH GRANT OPTION' ELSE '' END);
            RESET ROLE;
        END LOOP;
        IF jsonb_array_length(pending)=before_count THEN RAISE EXCEPTION '无法恢复授权链：%',target::regclass; END IF;
        remaining := pending;
    END LOOP;
    IF pg_temp.reset_acl(target,char_kind) IS DISTINCT FROM wanted THEN
        RAISE EXCEPTION '授权校验失败：%',target::regclass;
    END IF;
END
$fn$;

DO $restore$
DECLARE m jsonb; t text; r jsonb; old record; existing oid; wanted jsonb; next_id numeric; seed_max numeric; owner_name name;
BEGIN
    SELECT document INTO m FROM reset_manifest;
    FOR t IN SELECT jsonb_array_elements_text(m->'reset') LOOP
        existing := format('public.%I',t)::regclass;
        SELECT * INTO old FROM reset_object_acl WHERE kind='TABLE' AND object_name=t;
        IF FOUND THEN
            PERFORM pg_temp.reset_restore_acl(existing,'TABLE',old.owner_name,old.acl);
        ELSE
            EXECUTE format('GRANT SELECT,INSERT,UPDATE,DELETE ON TABLE %s TO sfjzcms_app',existing::regclass);
        END IF;
    END LOOP;
    FOR r IN SELECT * FROM jsonb_array_elements(m->'sequences') LOOP
        existing := format('public.%I',r->>'sequence_name')::regclass;
        SELECT * INTO old FROM reset_object_acl WHERE kind='SEQUENCE' AND object_name=r->>'sequence_name';
        IF FOUND THEN
            PERFORM pg_temp.reset_restore_acl(existing,'SEQUENCE',old.owner_name,old.acl);
        ELSE
            EXECUTE format('GRANT USAGE,SELECT ON SEQUENCE %s TO sfjzcms_app',existing::regclass);
        END IF;
        SELECT h.next_id INTO next_id FROM reset_highwater h WHERE sequence_name=r->>'sequence_name';
        EXECUTE format('SELECT coalesce(max(%I),0)+1 FROM public.%I',r->>'column_name',r->>'table_name') INTO seed_max;
        next_id := greatest(next_id,seed_max,(r->>'seqstart')::numeric);
        IF next_id>(r->>'seqmax')::numeric THEN RAISE EXCEPTION '种子超出序列范围：%',existing::regclass; END IF;
        -- ALTER SEQUENCE RESTART 可回滚；不使用对旧序列产生非事务副作用的 setval/nextval。
        EXECUTE format('ALTER SEQUENCE %s RESTART WITH %s',existing::regclass,next_id);
    END LOOP;
END
$restore$;

-- 菜单只改名称；保持所有 ID、权限、路由、父子关系、审计字段和角色授权。
UPDATE public.sys_menu m SET menu_name=r.new_name FROM reset_rca_menu r
WHERE m.menu_id=r.menu_id AND m.menu_name IS DISTINCT FROM r.new_name;

DO $verify$
DECLARE m jsonb; t text; actual bigint; expected bigint; rec record; obj jsonb; found_count bigint;
BEGIN
    SELECT document INTO m FROM reset_manifest;
    FOR t IN SELECT jsonb_array_elements_text(m->'reset') LOOP
        expected := coalesce((m->'seed_counts'->>t)::bigint,0);
        EXECUTE format('SELECT count(*) FROM public.%I',t) INTO actual;
        IF actual<>expected THEN RAISE EXCEPTION '% 行数错误：期望 %，实际 %',t,expected,actual; END IF;
    END LOOP;
    IF EXISTS (SELECT 1 FROM public.sf_dict_data d LEFT JOIN public.sf_dict_type t USING(dict_id)
               WHERE t.dict_id IS NULL OR d.del_flag<>'0' OR t.del_flag<>'0')
       OR EXISTS (SELECT 1 FROM public.sf_dict_ref r LEFT JOIN public.sf_dict_type t USING(dict_id)
                  LEFT JOIN public.sys_menu m ON m.menu_id=r.menu_id WHERE t.dict_id IS NULL OR m.menu_id IS NULL)
       OR EXISTS (SELECT 1 FROM public.sf_dict_type t LEFT JOIN public.sys_menu m USING(menu_id) WHERE m.menu_id IS NULL)
       OR EXISTS (SELECT 1 FROM public.sys_workflow_config c LEFT JOIN public.sys_menu m ON m.menu_id=c.form_type WHERE m.menu_id IS NULL) THEN
        RAISE EXCEPTION '种子字典/流程关联不完整';
    END IF;
    IF EXISTS (SELECT 1 FROM public.sys_workflow_config WHERE status<>1 OR version<>''
        OR manager_user_id IS NOT NULL OR manager_user_name<>'' OR config_fingerprint IS NOT NULL) THEN
        RAISE EXCEPTION '流程必须停用、未发布、无管理员';
    END IF;
    IF EXISTS (SELECT 1 FROM public.sys_workflow_config c CROSS JOIN LATERAL jsonb_path_query(c.config_json::jsonb,'strict $.** ? (@.type() == "object").keyvalue()') kv
        WHERE kv->>'key' IN ('roleId','userId','userName','nickName','staffIds','staff','scopeId','department','deptId','deptName','roleName','parallelRoles'))
       OR EXISTS (SELECT 1 FROM public.sys_workflow_config WHERE config_json::jsonb->'areaQualityMap'<>'[]'::jsonb)
       OR EXISTS (SELECT 1 FROM public.sys_workflow_config c CROSS JOIN LATERAL jsonb_array_elements(c.config_json::jsonb->'nodes') n
        WHERE n->>'role'<>'' OR n->'operatorConfigs'<>'{}'::jsonb OR n->'operatorUserIds'<>'[]'::jsonb
           OR n->'assignees'<>'[]'::jsonb OR n->'ccTargetIds'<>'[]'::jsonb) THEN
        RAISE EXCEPTION '流程 JSON 仍含环境身份绑定';
    END IF;
    FOR rec IN SELECT * FROM reset_protected_before LOOP
        IF pg_temp.reset_table_state(CASE WHEN rec.table_name='sfjz_migration.state' THEN 'sfjz_migration.state'::regclass
           ELSE format('public.%I',rec.table_name)::regclass END,rec.table_name='sys_menu') IS DISTINCT FROM rec.state THEN
            RAISE EXCEPTION '受保护表发生非授权变化：%',rec.table_name;
        END IF;
    END LOOP;
    FOR rec IN SELECT * FROM reset_protected_sequences LOOP
        IF pg_temp.reset_sequence_state(rec.sequence_oid) IS DISTINCT FROM rec.state THEN
            RAISE EXCEPTION '受保护序列发生变化：%',rec.sequence_oid::regclass;
        END IF;
    END LOOP;
    IF EXISTS (SELECT 1 FROM reset_rca_menu r JOIN public.sys_menu m USING(menu_id) WHERE m.menu_name<>r.new_name) THEN
        RAISE EXCEPTION 'RCA 菜单名称未更新';
    END IF;
    FOR obj IN SELECT * FROM jsonb_array_elements(m->'functions') LOOP
        IF md5(pg_get_functiondef(to_regprocedure(obj->>'signature'))) IS DISTINCT FROM obj->>'digest' THEN
            RAISE EXCEPTION '共享函数发生变化：%',obj->>'signature';
        END IF;
    END LOOP;
    FOR obj IN SELECT * FROM jsonb_array_elements(m->'indexes') LOOP
        IF (SELECT indexdef FROM pg_indexes WHERE schemaname='public' AND tablename=obj->>'tablename'
            AND indexname=obj->>'indexname') IS DISTINCT FROM obj->>'indexdef' THEN
            RAISE EXCEPTION '索引不完整：%',obj->>'indexname';
        END IF;
    END LOOP;
    FOR obj IN SELECT * FROM jsonb_array_elements(m->'triggers') LOOP
        IF (SELECT pg_get_triggerdef(tr.oid) FROM pg_trigger tr JOIN pg_class c ON c.oid=tr.tgrelid
            WHERE c.relnamespace='public'::regnamespace AND c.relname=obj->>'table_name'
            AND tr.tgname=obj->>'tgname' AND NOT tr.tgisinternal) IS DISTINCT FROM obj->>'definition' THEN
            RAISE EXCEPTION '触发器不完整：%',obj->>'tgname';
        END IF;
    END LOOP;
    SELECT count(*) INTO found_count FROM information_schema.columns WHERE table_schema='public' AND is_generated='ALWAYS'
        AND ((table_name='sf_work_contact_dqt_source' AND column_name='active_upload_id')
          OR (table_name='sys_workflow_task' AND column_name='notice_kind'));
    IF found_count<>2 THEN RAISE EXCEPTION '启动检查需要的生成列缺失'; END IF;
    RAISE NOTICE '业务重置校验通过：45 表重建，35 系统表受保护，种子数量 %',m->'seed_counts';
END
$verify$;

-- 汇总升级的提交前断言；任一对象缺失或定义不符，整份重置事务失败。
DO $verify_followups$
DECLARE expected record; actual record; found_count integer;
BEGIN
    FOR expected IN SELECT * FROM (VALUES
        ('sf_witness_notice','revision_root_id','bigint',true),
        ('sf_witness_notice','previous_notice_id','bigint',false),
        ('sf_witness_notice','revision_no','integer',true),
        ('sf_document_archive_attachment','source_storage_name','character varying(255)',false),
        ('sys_workflow_task','attachment_json','text',false)
    ) AS columns(table_name,column_name,type_name,not_null) LOOP
        SELECT format_type(a.atttypid,a.atttypmod) AS type_name,a.attnotnull AS not_null,
               pg_get_expr(d.adbin,d.adrelid) AS default_expression,
               col_description(a.attrelid,a.attnum) AS column_comment,
               a.attcollation AS collation_oid
        INTO actual FROM pg_attribute a
        LEFT JOIN pg_attrdef d ON d.adrelid=a.attrelid AND d.adnum=a.attnum
        WHERE a.attrelid=format('public.%I',expected.table_name)::regclass
          AND a.attname=expected.column_name AND NOT a.attisdropped;
        IF NOT FOUND OR actual.type_name IS DISTINCT FROM expected.type_name
           OR actual.not_null IS DISTINCT FROM expected.not_null OR actual.column_comment IS NULL THEN
            RAISE EXCEPTION '汇总升级字段校验失败：%.%',expected.table_name,expected.column_name;
        END IF;
        IF expected.column_name='revision_no' AND actual.default_expression IS DISTINCT FROM '1' THEN
            RAISE EXCEPTION '重发版本号默认值必须为1';
        END IF;
        IF expected.column_name='source_storage_name' AND actual.collation_oid<>'pg_catalog."C"'::regcollation THEN
            RAISE EXCEPTION '归档来源资源路径必须使用C排序规则';
        END IF;
    END LOOP;
    SELECT count(*) INTO found_count FROM (VALUES
        ('sf_witness_notice','uk_wn_revision',true,false),
        ('sf_witness_notice','idx_wn_current_revision',false,true),
        ('sf_witness_notice','uk_wn_previous_active',true,true),
        ('sf_document_archive_attachment','uk_sf_daa_point_source_active',true,true)
    ) AS expected_index(table_name,index_name,is_unique,is_partial)
    JOIN pg_class t ON t.relnamespace='public'::regnamespace AND t.relname=expected_index.table_name
    JOIN pg_index i ON i.indrelid=t.oid AND i.indisvalid AND i.indisready
        AND i.indisunique=expected_index.is_unique AND (i.indpred IS NOT NULL)=expected_index.is_partial
    JOIN pg_class ix ON ix.oid=i.indexrelid AND ix.relname=expected_index.index_name;
    IF found_count<>4 THEN RAISE EXCEPTION '汇总升级索引缺失或不可用'; END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='public.sf_witness_notice'::regclass
        AND conname='ck_wn_revision_no' AND contype='c' AND convalidated) THEN
        RAISE EXCEPTION '重发版本号正数约束缺失';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_trigger WHERE tgrelid='public.sf_witness_notice'::regclass
        AND tgname='trg_wn_init_revision' AND tgtype=7 AND tgenabled='O'
        AND tgfoid=to_regprocedure('public.sf_witness_notice_init_revision()')) THEN
        RAISE EXCEPTION '重发版本初始化触发器缺失或绑定错误';
    END IF;
    RAISE NOTICE '20261109 汇总升级校验通过：不合格重发、归档附件来源、个人办理附件';
END
$verify_followups$;

SELECT document->>'version' AS reset_version,document->>'exported_at' AS seed_exported_at,
       document->'seed_counts' AS seed_counts,document->>'seed_sha256' AS seed_sha256,
       document->>'ddl_sha256' AS ddl_sha256 FROM reset_manifest;
DROP FUNCTION pg_temp.reset_restore_acl(oid,text,name,jsonb);
DROP FUNCTION pg_temp.reset_acl(oid,"char");
DROP FUNCTION pg_temp.reset_sequence_state(oid);
DROP FUNCTION pg_temp.reset_table_state(oid,boolean);
COMMIT;
