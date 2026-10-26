-- 审计字段姓名快照与稳定用户ID升级（MySQL 8.0）。
-- create_by/update_by 保存姓名快照；create_user_id/update_user_id 保存稳定用户关联。
-- 仅唯一匹配有效 sys_user.user_name 时转换；系统值、重复账号和无法匹配值保留原文。

DROP PROCEDURE IF EXISTS sf_add_audit_user_id_column;
DELIMITER $$
CREATE PROCEDURE sf_add_audit_user_id_column(IN p_table_name VARCHAR(64), IN p_source_column VARCHAR(64), IN p_target_column VARCHAR(64), IN p_comment VARCHAR(64))
BEGIN
  DECLARE v_table_count INT DEFAULT 0;
  DECLARE v_source_count INT DEFAULT 0;
  DECLARE v_target_count INT DEFAULT 0;
  SELECT COUNT(*) INTO v_table_count FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name=p_table_name;
  SELECT COUNT(*) INTO v_source_count FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name=p_table_name AND column_name=p_source_column;
  SELECT COUNT(*) INTO v_target_count FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name=p_table_name AND column_name=p_target_column;
  IF v_table_count=1 AND v_source_count=1 AND v_target_count=0 THEN
    SET @audit_alter_sql=CONCAT('ALTER TABLE `',p_table_name,'` ADD COLUMN `',p_target_column,'` bigint DEFAULT NULL COMMENT ''',p_comment,''' AFTER `',p_source_column,'`');
    PREPARE audit_alter_stmt FROM @audit_alter_sql;
    EXECUTE audit_alter_stmt;
    DEALLOCATE PREPARE audit_alter_stmt;
  END IF;
END$$
DELIMITER ;

CALL sf_add_audit_user_id_column('sys_dept','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sys_dept','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sys_user','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sys_user','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sys_role','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sys_role','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sys_menu','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sys_menu','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sys_dict_type','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sys_dict_type','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sys_dict_data','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sys_dict_data','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sf_dict_type','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sf_dict_type','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sf_dict_data','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sf_dict_data','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sf_dict_ref','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sf_cnnc_quality_plan_change','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sf_cnnc_quality_plan_change','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sf_component_plan','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sf_component_plan','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sf_component_plan_detail','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sf_component_plan_detail','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sf_dispatch_plan','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sf_dispatch_plan','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sf_dispatch_plan_detail','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sf_dispatch_plan_detail','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sf_document_archive_package','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sf_document_archive_package','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sf_document_archive_point','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sf_document_archive_point','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sf_document_archive_attachment','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sf_document_archive_attachment','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sys_form_code','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sys_form_code','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sf_internal_witness_plan','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sf_internal_witness_plan','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sf_nuclear_quality_plan','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sf_nuclear_quality_plan','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sf_witness_notice','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sf_witness_notice','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sf_kb_document','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sf_kb_document','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sf_kb_document_revision','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sf_kb_document_tag','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sf_kb_document_tag','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sf_kb_attachment','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sf_kb_attachment','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sys_mail_task','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sys_mail_template','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sys_mail_template','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sys_notification_rule','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sys_notification_rule','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sys_notification_rule_recipient','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sys_notification_rule_recipient','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sys_business_notification','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sys_business_notification','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sys_notification_sync_job','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sys_notification_sync_job','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sf_quality_monitor_release','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sf_quality_monitor_release','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sf_rca_report','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sf_rca_report','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sf_supervision_agreement','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sf_supervision_agreement','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sf_supplier_witness_plan','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sf_supplier_witness_plan','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sys_table_form_field_default','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sys_table_form_field_default','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sys_table_column_default','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sys_table_column_default','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sys_user_table_column_preference','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sys_user_table_column_preference','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sf_witness_point_template','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sf_witness_point_template','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sf_work_area_staff','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sf_work_area_staff','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sf_work_contact_dqt_source','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sf_work_contact_dqt_source','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sf_dqt_upload_record','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sf_dqt_upload_record','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sf_work_contact_attachment_receipt','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sf_work_contact','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sf_work_contact','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sys_workflow_config','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sys_workflow_config','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sys_workflow_instance','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sys_workflow_instance','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sys_workflow_task','update_by','update_user_id','更新人用户ID');
CALL sf_add_audit_user_id_column('sys_workflow_config_snapshot','create_by','create_user_id','创建人用户ID');
CALL sf_add_audit_user_id_column('sys_workflow_message','create_by','create_user_id','创建人用户ID');
DROP PROCEDURE IF EXISTS sf_add_audit_user_id_column;

DROP TEMPORARY TABLE IF EXISTS tmp_sf_audit_identity_map;
CREATE TEMPORARY TABLE tmp_sf_audit_identity_map AS
SELECT user_name, MIN(user_id) AS user_id, COALESCE(NULLIF(MIN(nick_name),''),user_name) AS display_name
FROM sys_user WHERE del_flag='0' AND NULLIF(TRIM(user_name),'') IS NOT NULL
GROUP BY user_name HAVING COUNT(*)=1;
ALTER TABLE tmp_sf_audit_identity_map ADD PRIMARY KEY(user_name);

UPDATE sys_dept t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sys_dept t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sys_user t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sys_user t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sys_role t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sys_role t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sys_menu t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sys_menu t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sys_dict_type t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sys_dict_type t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sys_dict_data t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sys_dict_data t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sf_dict_type t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sf_dict_type t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sf_dict_data t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sf_dict_data t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sf_dict_ref t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sf_cnnc_quality_plan_change t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sf_cnnc_quality_plan_change t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sf_component_plan t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sf_component_plan t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sf_component_plan_detail t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sf_component_plan_detail t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sf_dispatch_plan t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sf_dispatch_plan t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sf_dispatch_plan_detail t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sf_dispatch_plan_detail t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sf_document_archive_package t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sf_document_archive_package t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sf_document_archive_point t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sf_document_archive_point t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sf_document_archive_attachment t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sf_document_archive_attachment t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sys_form_code t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sys_form_code t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sf_internal_witness_plan t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sf_internal_witness_plan t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sf_nuclear_quality_plan t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sf_nuclear_quality_plan t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sf_witness_notice t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sf_witness_notice t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sf_kb_document t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sf_kb_document t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sf_kb_document_revision t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sf_kb_document_tag t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sf_kb_document_tag t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sf_kb_attachment t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sf_kb_attachment t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sys_mail_task t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sys_mail_template t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sys_mail_template t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sys_notification_rule t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sys_notification_rule t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sys_notification_rule_recipient t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sys_notification_rule_recipient t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sys_business_notification t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sys_business_notification t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sys_notification_sync_job t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sys_notification_sync_job t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sf_quality_monitor_release t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sf_quality_monitor_release t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sf_rca_report t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sf_rca_report t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sf_supervision_agreement t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sf_supervision_agreement t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sf_supplier_witness_plan t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sf_supplier_witness_plan t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sys_table_form_field_default t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sys_table_form_field_default t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sys_table_column_default t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sys_table_column_default t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sys_user_table_column_preference t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sys_user_table_column_preference t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sf_witness_point_template t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sf_witness_point_template t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sf_work_area_staff t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sf_work_area_staff t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sf_work_contact_dqt_source t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sf_work_contact_dqt_source t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sf_dqt_upload_record t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sf_dqt_upload_record t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sf_work_contact_attachment_receipt t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sf_work_contact t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sf_work_contact t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sys_workflow_config t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sys_workflow_config t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sys_workflow_instance t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sys_workflow_instance t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sys_workflow_task t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.update_by SET t.update_user_id=COALESCE(t.update_user_id,m.user_id), t.update_by=m.display_name;
UPDATE sys_workflow_config_snapshot t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
UPDATE sys_workflow_message t JOIN tmp_sf_audit_identity_map m ON m.user_name=t.create_by SET t.create_user_id=COALESCE(t.create_user_id,m.user_id), t.create_by=m.display_name;
DROP TEMPORARY TABLE IF EXISTS tmp_sf_audit_identity_map;

DROP FUNCTION IF EXISTS sf_audit_resolve_user_id;
DROP FUNCTION IF EXISTS sf_audit_resolve_display_name;
DELIMITER $$
CREATE FUNCTION sf_audit_resolve_user_id(p_value VARCHAR(64)) RETURNS BIGINT READS SQL DATA
BEGIN
  DECLARE v_count INT DEFAULT 0;
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NULLIF(TRIM(p_value),'') IS NULL THEN RETURN NULL; END IF;
  SELECT COUNT(*),MIN(user_id) INTO v_count,v_user_id FROM sys_user WHERE user_name=p_value AND del_flag='0';
  RETURN IF(v_count=1,v_user_id,NULL);
END$$
CREATE FUNCTION sf_audit_resolve_display_name(p_value VARCHAR(64)) RETURNS VARCHAR(64) READS SQL DATA
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  DECLARE v_display_name VARCHAR(64) DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(p_value);
  IF v_user_id IS NULL THEN RETURN p_value; END IF;
  SELECT COALESCE(NULLIF(nick_name,''),user_name) INTO v_display_name FROM sys_user WHERE user_id=v_user_id LIMIT 1;
  RETURN COALESCE(v_display_name,p_value);
END$$
DELIMITER ;

DROP TRIGGER IF EXISTS trg_audit_sys_dept_bi;
DROP TRIGGER IF EXISTS trg_audit_sys_dept_bu;
DROP TRIGGER IF EXISTS trg_audit_sys_user_bi;
DROP TRIGGER IF EXISTS trg_audit_sys_user_bu;
DROP TRIGGER IF EXISTS trg_audit_sys_role_bi;
DROP TRIGGER IF EXISTS trg_audit_sys_role_bu;
DROP TRIGGER IF EXISTS trg_audit_sys_menu_bi;
DROP TRIGGER IF EXISTS trg_audit_sys_menu_bu;
DROP TRIGGER IF EXISTS trg_audit_sys_dict_type_bi;
DROP TRIGGER IF EXISTS trg_audit_sys_dict_type_bu;
DROP TRIGGER IF EXISTS trg_audit_sys_dict_data_bi;
DROP TRIGGER IF EXISTS trg_audit_sys_dict_data_bu;
DROP TRIGGER IF EXISTS trg_audit_sf_dict_type_bi;
DROP TRIGGER IF EXISTS trg_audit_sf_dict_type_bu;
DROP TRIGGER IF EXISTS trg_audit_sf_dict_data_bi;
DROP TRIGGER IF EXISTS trg_audit_sf_dict_data_bu;
DROP TRIGGER IF EXISTS trg_audit_sf_dict_ref_bi;
DROP TRIGGER IF EXISTS trg_audit_sf_dict_ref_bu;
DROP TRIGGER IF EXISTS trg_audit_sf_cnnc_quality_plan_change_bi;
DROP TRIGGER IF EXISTS trg_audit_sf_cnnc_quality_plan_change_bu;
DROP TRIGGER IF EXISTS trg_audit_sf_component_plan_bi;
DROP TRIGGER IF EXISTS trg_audit_sf_component_plan_bu;
DROP TRIGGER IF EXISTS trg_audit_sf_component_plan_detail_bi;
DROP TRIGGER IF EXISTS trg_audit_sf_component_plan_detail_bu;
DROP TRIGGER IF EXISTS trg_audit_sf_dispatch_plan_bi;
DROP TRIGGER IF EXISTS trg_audit_sf_dispatch_plan_bu;
DROP TRIGGER IF EXISTS trg_audit_sf_dispatch_plan_detail_bi;
DROP TRIGGER IF EXISTS trg_audit_sf_dispatch_plan_detail_bu;
DROP TRIGGER IF EXISTS trg_audit_sf_document_archive_package_bi;
DROP TRIGGER IF EXISTS trg_audit_sf_document_archive_package_bu;
DROP TRIGGER IF EXISTS trg_audit_sf_document_archive_point_bi;
DROP TRIGGER IF EXISTS trg_audit_sf_document_archive_point_bu;
DROP TRIGGER IF EXISTS trg_audit_sf_document_archive_attachment_bi;
DROP TRIGGER IF EXISTS trg_audit_sf_document_archive_attachment_bu;
DROP TRIGGER IF EXISTS trg_audit_sys_form_code_bi;
DROP TRIGGER IF EXISTS trg_audit_sys_form_code_bu;
DROP TRIGGER IF EXISTS trg_audit_sf_internal_witness_plan_bi;
DROP TRIGGER IF EXISTS trg_audit_sf_internal_witness_plan_bu;
DROP TRIGGER IF EXISTS trg_audit_sf_nuclear_quality_plan_bi;
DROP TRIGGER IF EXISTS trg_audit_sf_nuclear_quality_plan_bu;
DROP TRIGGER IF EXISTS trg_audit_sf_witness_notice_bi;
DROP TRIGGER IF EXISTS trg_audit_sf_witness_notice_bu;
DROP TRIGGER IF EXISTS trg_audit_sf_kb_document_bi;
DROP TRIGGER IF EXISTS trg_audit_sf_kb_document_bu;
DROP TRIGGER IF EXISTS trg_audit_sf_kb_document_revision_bi;
DROP TRIGGER IF EXISTS trg_audit_sf_kb_document_revision_bu;
DROP TRIGGER IF EXISTS trg_audit_sf_kb_document_tag_bi;
DROP TRIGGER IF EXISTS trg_audit_sf_kb_document_tag_bu;
DROP TRIGGER IF EXISTS trg_audit_sf_kb_attachment_bi;
DROP TRIGGER IF EXISTS trg_audit_sf_kb_attachment_bu;
DROP TRIGGER IF EXISTS trg_audit_sys_mail_task_bi;
DROP TRIGGER IF EXISTS trg_audit_sys_mail_task_bu;
DROP TRIGGER IF EXISTS trg_audit_sys_mail_template_bi;
DROP TRIGGER IF EXISTS trg_audit_sys_mail_template_bu;
DROP TRIGGER IF EXISTS trg_audit_sys_notification_rule_bi;
DROP TRIGGER IF EXISTS trg_audit_sys_notification_rule_bu;
DROP TRIGGER IF EXISTS trg_audit_sys_notification_rule_recipient_bi;
DROP TRIGGER IF EXISTS trg_audit_sys_notification_rule_recipient_bu;
DROP TRIGGER IF EXISTS trg_audit_sys_business_notification_bi;
DROP TRIGGER IF EXISTS trg_audit_sys_business_notification_bu;
DROP TRIGGER IF EXISTS trg_audit_sys_notification_sync_job_bi;
DROP TRIGGER IF EXISTS trg_audit_sys_notification_sync_job_bu;
DROP TRIGGER IF EXISTS trg_audit_sf_quality_monitor_release_bi;
DROP TRIGGER IF EXISTS trg_audit_sf_quality_monitor_release_bu;
DROP TRIGGER IF EXISTS trg_audit_sf_rca_report_bi;
DROP TRIGGER IF EXISTS trg_audit_sf_rca_report_bu;
DROP TRIGGER IF EXISTS trg_audit_sf_supervision_agreement_bi;
DROP TRIGGER IF EXISTS trg_audit_sf_supervision_agreement_bu;
DROP TRIGGER IF EXISTS trg_audit_sf_supplier_witness_plan_bi;
DROP TRIGGER IF EXISTS trg_audit_sf_supplier_witness_plan_bu;
DROP TRIGGER IF EXISTS trg_audit_sys_table_form_field_default_bi;
DROP TRIGGER IF EXISTS trg_audit_sys_table_form_field_default_bu;
DROP TRIGGER IF EXISTS trg_audit_sys_table_column_default_bi;
DROP TRIGGER IF EXISTS trg_audit_sys_table_column_default_bu;
DROP TRIGGER IF EXISTS trg_audit_sys_user_table_column_preference_bi;
DROP TRIGGER IF EXISTS trg_audit_sys_user_table_column_preference_bu;
DROP TRIGGER IF EXISTS trg_audit_sf_witness_point_template_bi;
DROP TRIGGER IF EXISTS trg_audit_sf_witness_point_template_bu;
DROP TRIGGER IF EXISTS trg_audit_sf_work_area_staff_bi;
DROP TRIGGER IF EXISTS trg_audit_sf_work_area_staff_bu;
DROP TRIGGER IF EXISTS trg_audit_sf_work_contact_dqt_source_bi;
DROP TRIGGER IF EXISTS trg_audit_sf_work_contact_dqt_source_bu;
DROP TRIGGER IF EXISTS trg_audit_sf_dqt_upload_record_bi;
DROP TRIGGER IF EXISTS trg_audit_sf_dqt_upload_record_bu;
DROP TRIGGER IF EXISTS trg_audit_sf_work_contact_attachment_receipt_bi;
DROP TRIGGER IF EXISTS trg_audit_sf_work_contact_attachment_receipt_bu;
DROP TRIGGER IF EXISTS trg_audit_sf_work_contact_bi;
DROP TRIGGER IF EXISTS trg_audit_sf_work_contact_bu;
DROP TRIGGER IF EXISTS trg_audit_sys_workflow_config_bi;
DROP TRIGGER IF EXISTS trg_audit_sys_workflow_config_bu;
DROP TRIGGER IF EXISTS trg_audit_sys_workflow_instance_bi;
DROP TRIGGER IF EXISTS trg_audit_sys_workflow_instance_bu;
DROP TRIGGER IF EXISTS trg_audit_sys_workflow_task_bi;
DROP TRIGGER IF EXISTS trg_audit_sys_workflow_task_bu;
DROP TRIGGER IF EXISTS trg_audit_sys_workflow_config_snapshot_bi;
DROP TRIGGER IF EXISTS trg_audit_sys_workflow_config_snapshot_bu;
DROP TRIGGER IF EXISTS trg_audit_sys_workflow_message_bi;
DROP TRIGGER IF EXISTS trg_audit_sys_workflow_message_bu;
DELIMITER $$
CREATE TRIGGER trg_audit_sys_dept_bi BEFORE INSERT ON sys_dept FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sys_dept_bu BEFORE UPDATE ON sys_dept FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sys_user_bi BEFORE INSERT ON sys_user FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sys_user_bu BEFORE UPDATE ON sys_user FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sys_role_bi BEFORE INSERT ON sys_role FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sys_role_bu BEFORE UPDATE ON sys_role FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sys_menu_bi BEFORE INSERT ON sys_menu FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sys_menu_bu BEFORE UPDATE ON sys_menu FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sys_dict_type_bi BEFORE INSERT ON sys_dict_type FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sys_dict_type_bu BEFORE UPDATE ON sys_dict_type FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sys_dict_data_bi BEFORE INSERT ON sys_dict_data FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sys_dict_data_bu BEFORE UPDATE ON sys_dict_data FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_dict_type_bi BEFORE INSERT ON sf_dict_type FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_dict_type_bu BEFORE UPDATE ON sf_dict_type FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_dict_data_bi BEFORE INSERT ON sf_dict_data FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_dict_data_bu BEFORE UPDATE ON sf_dict_data FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_dict_ref_bi BEFORE INSERT ON sf_dict_ref FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_dict_ref_bu BEFORE UPDATE ON sf_dict_ref FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=NULL;
END$$
CREATE TRIGGER trg_audit_sf_cnnc_quality_plan_change_bi BEFORE INSERT ON sf_cnnc_quality_plan_change FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_cnnc_quality_plan_change_bu BEFORE UPDATE ON sf_cnnc_quality_plan_change FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_component_plan_bi BEFORE INSERT ON sf_component_plan FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_component_plan_bu BEFORE UPDATE ON sf_component_plan FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_component_plan_detail_bi BEFORE INSERT ON sf_component_plan_detail FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_component_plan_detail_bu BEFORE UPDATE ON sf_component_plan_detail FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_dispatch_plan_bi BEFORE INSERT ON sf_dispatch_plan FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_dispatch_plan_bu BEFORE UPDATE ON sf_dispatch_plan FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_dispatch_plan_detail_bi BEFORE INSERT ON sf_dispatch_plan_detail FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_dispatch_plan_detail_bu BEFORE UPDATE ON sf_dispatch_plan_detail FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_document_archive_package_bi BEFORE INSERT ON sf_document_archive_package FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_document_archive_package_bu BEFORE UPDATE ON sf_document_archive_package FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_document_archive_point_bi BEFORE INSERT ON sf_document_archive_point FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_document_archive_point_bu BEFORE UPDATE ON sf_document_archive_point FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_document_archive_attachment_bi BEFORE INSERT ON sf_document_archive_attachment FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_document_archive_attachment_bu BEFORE UPDATE ON sf_document_archive_attachment FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sys_form_code_bi BEFORE INSERT ON sys_form_code FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sys_form_code_bu BEFORE UPDATE ON sys_form_code FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_internal_witness_plan_bi BEFORE INSERT ON sf_internal_witness_plan FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_internal_witness_plan_bu BEFORE UPDATE ON sf_internal_witness_plan FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_nuclear_quality_plan_bi BEFORE INSERT ON sf_nuclear_quality_plan FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_nuclear_quality_plan_bu BEFORE UPDATE ON sf_nuclear_quality_plan FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_witness_notice_bi BEFORE INSERT ON sf_witness_notice FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_witness_notice_bu BEFORE UPDATE ON sf_witness_notice FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_kb_document_bi BEFORE INSERT ON sf_kb_document FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_kb_document_bu BEFORE UPDATE ON sf_kb_document FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_kb_document_revision_bi BEFORE INSERT ON sf_kb_document_revision FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_kb_document_revision_bu BEFORE UPDATE ON sf_kb_document_revision FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=NULL;
END$$
CREATE TRIGGER trg_audit_sf_kb_document_tag_bi BEFORE INSERT ON sf_kb_document_tag FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_kb_document_tag_bu BEFORE UPDATE ON sf_kb_document_tag FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_kb_attachment_bi BEFORE INSERT ON sf_kb_attachment FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_kb_attachment_bu BEFORE UPDATE ON sf_kb_attachment FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sys_mail_task_bi BEFORE INSERT ON sys_mail_task FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sys_mail_task_bu BEFORE UPDATE ON sys_mail_task FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sys_mail_template_bi BEFORE INSERT ON sys_mail_template FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sys_mail_template_bu BEFORE UPDATE ON sys_mail_template FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sys_notification_rule_bi BEFORE INSERT ON sys_notification_rule FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sys_notification_rule_bu BEFORE UPDATE ON sys_notification_rule FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sys_notification_rule_recipient_bi BEFORE INSERT ON sys_notification_rule_recipient FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sys_notification_rule_recipient_bu BEFORE UPDATE ON sys_notification_rule_recipient FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sys_business_notification_bi BEFORE INSERT ON sys_business_notification FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sys_business_notification_bu BEFORE UPDATE ON sys_business_notification FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sys_notification_sync_job_bi BEFORE INSERT ON sys_notification_sync_job FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sys_notification_sync_job_bu BEFORE UPDATE ON sys_notification_sync_job FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_quality_monitor_release_bi BEFORE INSERT ON sf_quality_monitor_release FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_quality_monitor_release_bu BEFORE UPDATE ON sf_quality_monitor_release FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_rca_report_bi BEFORE INSERT ON sf_rca_report FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_rca_report_bu BEFORE UPDATE ON sf_rca_report FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_supervision_agreement_bi BEFORE INSERT ON sf_supervision_agreement FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_supervision_agreement_bu BEFORE UPDATE ON sf_supervision_agreement FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_supplier_witness_plan_bi BEFORE INSERT ON sf_supplier_witness_plan FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_supplier_witness_plan_bu BEFORE UPDATE ON sf_supplier_witness_plan FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sys_table_form_field_default_bi BEFORE INSERT ON sys_table_form_field_default FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sys_table_form_field_default_bu BEFORE UPDATE ON sys_table_form_field_default FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sys_table_column_default_bi BEFORE INSERT ON sys_table_column_default FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sys_table_column_default_bu BEFORE UPDATE ON sys_table_column_default FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sys_user_table_column_preference_bi BEFORE INSERT ON sys_user_table_column_preference FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sys_user_table_column_preference_bu BEFORE UPDATE ON sys_user_table_column_preference FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_witness_point_template_bi BEFORE INSERT ON sf_witness_point_template FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_witness_point_template_bu BEFORE UPDATE ON sf_witness_point_template FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_work_area_staff_bi BEFORE INSERT ON sf_work_area_staff FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_work_area_staff_bu BEFORE UPDATE ON sf_work_area_staff FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_work_contact_dqt_source_bi BEFORE INSERT ON sf_work_contact_dqt_source FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_work_contact_dqt_source_bu BEFORE UPDATE ON sf_work_contact_dqt_source FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_dqt_upload_record_bi BEFORE INSERT ON sf_dqt_upload_record FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_dqt_upload_record_bu BEFORE UPDATE ON sf_dqt_upload_record FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_work_contact_attachment_receipt_bi BEFORE INSERT ON sf_work_contact_attachment_receipt FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_work_contact_attachment_receipt_bu BEFORE UPDATE ON sf_work_contact_attachment_receipt FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=NULL;
END$$
CREATE TRIGGER trg_audit_sf_work_contact_bi BEFORE INSERT ON sf_work_contact FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sf_work_contact_bu BEFORE UPDATE ON sf_work_contact FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sys_workflow_config_bi BEFORE INSERT ON sys_workflow_config FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sys_workflow_config_bu BEFORE UPDATE ON sys_workflow_config FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sys_workflow_instance_bi BEFORE INSERT ON sys_workflow_instance FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sys_workflow_instance_bu BEFORE UPDATE ON sys_workflow_instance FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sys_workflow_task_bi BEFORE INSERT ON sys_workflow_task FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.update_user_id=v_user_id;
    SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sys_workflow_task_bu BEFORE UPDATE ON sys_workflow_task FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  IF NOT (NEW.update_by <=> OLD.update_by) THEN
    SET v_user_id=sf_audit_resolve_user_id(NEW.update_by);
    IF v_user_id IS NOT NULL THEN
      SET NEW.update_user_id=v_user_id;
      SET NEW.update_by=sf_audit_resolve_display_name(NEW.update_by);
    END IF;
  END IF;
END$$
CREATE TRIGGER trg_audit_sys_workflow_config_snapshot_bi BEFORE INSERT ON sys_workflow_config_snapshot FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sys_workflow_config_snapshot_bu BEFORE UPDATE ON sys_workflow_config_snapshot FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=NULL;
END$$
CREATE TRIGGER trg_audit_sys_workflow_message_bi BEFORE INSERT ON sys_workflow_message FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=sf_audit_resolve_user_id(NEW.create_by);
  IF v_user_id IS NOT NULL THEN
    SET NEW.create_user_id=v_user_id;
    SET NEW.create_by=sf_audit_resolve_display_name(NEW.create_by);
  END IF;
END$$
CREATE TRIGGER trg_audit_sys_workflow_message_bu BEFORE UPDATE ON sys_workflow_message FOR EACH ROW
BEGIN
  DECLARE v_user_id BIGINT DEFAULT NULL;
  SET v_user_id=NULL;
END$$
DELIMITER ;

SELECT DATABASE() AS upgraded_database,
 (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND column_name='create_user_id') AS create_user_id_columns,
 (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND column_name='update_user_id') AS update_user_id_columns,
 (SELECT COUNT(*) FROM information_schema.triggers WHERE trigger_schema=DATABASE() AND trigger_name LIKE 'trg_audit\\_%') AS audit_triggers;
