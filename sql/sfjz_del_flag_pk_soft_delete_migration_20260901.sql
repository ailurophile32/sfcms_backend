-- 统一逻辑删除标记总迁移脚本。
-- 规则：del_flag = '0' 表示未删除；已删除行的 del_flag 写入本行自增主键值，避免唯一键中 del_flag 固定值导致重复冲突。
-- 范围：本脚本整合本次 del_flag 字段扩展、历史数据回填、主数据唯一键调整。
-- 注意：执行前请先备份数据库；回滚只能恢复结构，不能安全还原历史固定删除值。

DELIMITER $$

DROP PROCEDURE IF EXISTS `sp_sfjz_del_flag_exec`$$
CREATE PROCEDURE `sp_sfjz_del_flag_exec`(IN p_sql TEXT)
BEGIN
    SET @sfjz_del_flag_sql = p_sql;
    PREPARE sfjz_del_flag_stmt FROM @sfjz_del_flag_sql;
    EXECUTE sfjz_del_flag_stmt;
    DEALLOCATE PREPARE sfjz_del_flag_stmt;
END$$

DROP PROCEDURE IF EXISTS `sp_sfjz_del_flag_column`$$
CREATE PROCEDURE `sp_sfjz_del_flag_column`(
    IN p_table_name varchar(64),
    IN p_after_column varchar(64),
    IN p_nullable varchar(20)
)
BEGIN
    DECLARE v_table_exists int DEFAULT 0;
    DECLARE v_column_exists int DEFAULT 0;
    DECLARE v_after_exists int DEFAULT 0;
    DECLARE v_null_part varchar(20);
    DECLARE v_after_part varchar(128);

    SELECT COUNT(1) INTO v_table_exists
      FROM information_schema.tables
     WHERE table_schema = DATABASE()
       AND table_name = p_table_name;

    IF v_table_exists > 0 THEN
        SELECT COUNT(1) INTO v_column_exists
          FROM information_schema.columns
         WHERE table_schema = DATABASE()
           AND table_name = p_table_name
           AND column_name = 'del_flag';

        SET v_null_part = IF(UPPER(p_nullable) = 'NULL', 'NULL', 'NOT NULL');

        IF v_column_exists > 0 THEN
            CALL `sp_sfjz_del_flag_exec`(
                CONCAT('UPDATE `', p_table_name, '` SET `del_flag` = ''0'' WHERE `del_flag` IS NULL')
            );
            CALL `sp_sfjz_del_flag_exec`(
                CONCAT(
                    'ALTER TABLE `', p_table_name, '` MODIFY COLUMN `del_flag` varchar(20) ',
                    v_null_part,
                    ' DEFAULT ''0'' COMMENT ''删除标记：0未删除，删除后写入本行自增主键值'''
                )
            );
        ELSE
            SET v_after_part = '';
            IF p_after_column IS NOT NULL AND p_after_column <> '' THEN
                SELECT COUNT(1) INTO v_after_exists
                  FROM information_schema.columns
                 WHERE table_schema = DATABASE()
                   AND table_name = p_table_name
                   AND column_name = p_after_column;
                IF v_after_exists > 0 THEN
                    SET v_after_part = CONCAT(' AFTER `', p_after_column, '`');
                END IF;
            END IF;

            CALL `sp_sfjz_del_flag_exec`(
                CONCAT(
                    'ALTER TABLE `', p_table_name, '` ADD COLUMN `del_flag` varchar(20) ',
                    v_null_part,
                    ' DEFAULT ''0'' COMMENT ''删除标记：0未删除，删除后写入本行自增主键值''',
                    v_after_part
                )
            );
        END IF;
    END IF;
END$$

DROP PROCEDURE IF EXISTS `sp_sfjz_del_flag_backfill`$$
CREATE PROCEDURE `sp_sfjz_del_flag_backfill`(
    IN p_table_name varchar(64),
    IN p_pk_column varchar(64)
)
BEGIN
    DECLARE v_ready int DEFAULT 0;

    SELECT COUNT(1) INTO v_ready
      FROM information_schema.columns
     WHERE table_schema = DATABASE()
       AND table_name = p_table_name
       AND column_name IN ('del_flag', p_pk_column);

    IF v_ready = 2 THEN
        CALL `sp_sfjz_del_flag_exec`(
            CONCAT(
                'UPDATE `', p_table_name, '` SET `del_flag` = CAST(`', p_pk_column, '` AS CHAR) ',
                'WHERE `del_flag` <> ''0'''
            )
        );
    END IF;
END$$

DROP PROCEDURE IF EXISTS `sp_sfjz_del_flag_unique`$$
CREATE PROCEDURE `sp_sfjz_del_flag_unique`(
    IN p_table_name varchar(64),
    IN p_index_name varchar(64),
    IN p_columns text
)
BEGIN
    DECLARE v_table_exists int DEFAULT 0;
    DECLARE v_index_exists int DEFAULT 0;

    SELECT COUNT(1) INTO v_table_exists
      FROM information_schema.tables
     WHERE table_schema = DATABASE()
       AND table_name = p_table_name;

    IF v_table_exists > 0 THEN
        SELECT COUNT(1) INTO v_index_exists
          FROM information_schema.statistics
         WHERE table_schema = DATABASE()
           AND table_name = p_table_name
           AND index_name = p_index_name;

        IF v_index_exists > 0 THEN
            CALL `sp_sfjz_del_flag_exec`(
                CONCAT('ALTER TABLE `', p_table_name, '` DROP INDEX `', p_index_name, '`')
            );
        END IF;

        CALL `sp_sfjz_del_flag_exec`(
            CONCAT('ALTER TABLE `', p_table_name, '` ADD UNIQUE KEY `', p_index_name, '` (', p_columns, ')')
        );
    END IF;
END$$

DELIMITER ;

-- 1. 统一 del_flag 字段类型。
CALL `sp_sfjz_del_flag_column`('sys_dept', '', 'NOT NULL');
CALL `sp_sfjz_del_flag_column`('sys_user', '', 'NOT NULL');
CALL `sp_sfjz_del_flag_column`('sys_role', '', 'NOT NULL');
CALL `sp_sfjz_del_flag_column`('sys_menu', 'status', 'NOT NULL');
CALL `sp_sfjz_del_flag_column`('sys_dict_type', 'status', 'NOT NULL');
CALL `sp_sfjz_del_flag_column`('sys_dict_data', 'status', 'NOT NULL');
CALL `sp_sfjz_del_flag_column`('sf_dict_type', 'status', 'NOT NULL');
CALL `sp_sfjz_del_flag_column`('sf_dict_data', 'status', 'NOT NULL');
CALL `sp_sfjz_del_flag_column`('sys_form_code', '', 'NOT NULL');
CALL `sp_sfjz_del_flag_column`('sys_workflow_config', '', 'NOT NULL');
CALL `sp_sfjz_del_flag_column`('sys_workflow_instance', '', 'NOT NULL');
CALL `sp_sfjz_del_flag_column`('sys_workflow_task', '', 'NOT NULL');
CALL `sp_sfjz_del_flag_column`('sys_workflow_log', '', 'NOT NULL');
CALL `sp_sfjz_del_flag_column`('sys_workflow_message', '', 'NOT NULL');
CALL `sp_sfjz_del_flag_column`('sys_workflow_message_recipient', '', 'NOT NULL');
CALL `sp_sfjz_del_flag_column`('sf_component_plan', '', 'NOT NULL');
CALL `sp_sfjz_del_flag_column`('sf_component_plan_detail', '', 'NOT NULL');
CALL `sp_sfjz_del_flag_column`('sf_dispatch_plan', '', 'NOT NULL');
CALL `sp_sfjz_del_flag_column`('sf_dispatch_plan_detail', '', 'NOT NULL');
CALL `sp_sfjz_del_flag_column`('sf_dispatch_import_log', '', 'NOT NULL');
CALL `sp_sfjz_del_flag_column`('sf_supervision_agreement', '', 'NOT NULL');
CALL `sp_sfjz_del_flag_column`('sf_cnnc_quality_plan_change', '', 'NOT NULL');
CALL `sp_sfjz_del_flag_column`('sf_internal_witness_plan', '', 'NOT NULL');
CALL `sp_sfjz_del_flag_column`('sf_witness_notice', '', 'NOT NULL');
CALL `sp_sfjz_del_flag_column`('sf_nuclear_quality_plan', '', 'NOT NULL');
CALL `sp_sfjz_del_flag_column`('sf_quality_monitor_release', '', 'NOT NULL');
CALL `sp_sfjz_del_flag_column`('sf_rca_report', '', 'NOT NULL');
CALL `sp_sfjz_del_flag_column`('sf_work_contact', '', 'NOT NULL');
CALL `sp_sfjz_del_flag_column`('sf_work_contact_dqt_source', '', 'NOT NULL');
CALL `sp_sfjz_del_flag_column`('sf_dqt_upload_record', '', 'NOT NULL');
CALL `sp_sfjz_del_flag_column`('sf_kb_document', '', 'NOT NULL');
CALL `sp_sfjz_del_flag_column`('sf_kb_document_revision', '', 'NOT NULL');
CALL `sp_sfjz_del_flag_column`('sf_kb_attachment', '', 'NOT NULL');
CALL `sp_sfjz_del_flag_column`('sf_kb_document_tag', '', 'NOT NULL');
CALL `sp_sfjz_del_flag_column`('sf_witness_point_template', 'create_user_id', 'NOT NULL');
CALL `sp_sfjz_del_flag_column`('sf_work_area_staff', 'create_user_id', 'NOT NULL');

-- 2. 历史已删除数据统一回填为本行主键值。
CALL `sp_sfjz_del_flag_backfill`('sys_dept', 'dept_id');
CALL `sp_sfjz_del_flag_backfill`('sys_user', 'user_id');
CALL `sp_sfjz_del_flag_backfill`('sys_role', 'role_id');
CALL `sp_sfjz_del_flag_backfill`('sys_menu', 'menu_id');
CALL `sp_sfjz_del_flag_backfill`('sys_dict_type', 'dict_id');
CALL `sp_sfjz_del_flag_backfill`('sys_dict_data', 'dict_code');
CALL `sp_sfjz_del_flag_backfill`('sf_dict_type', 'dict_id');
CALL `sp_sfjz_del_flag_backfill`('sf_dict_data', 'dict_code');
CALL `sp_sfjz_del_flag_backfill`('sys_form_code', 'rule_id');
CALL `sp_sfjz_del_flag_backfill`('sys_workflow_config', 'config_id');
CALL `sp_sfjz_del_flag_backfill`('sys_workflow_instance', 'instance_id');
CALL `sp_sfjz_del_flag_backfill`('sys_workflow_task', 'task_id');
CALL `sp_sfjz_del_flag_backfill`('sys_workflow_log', 'log_id');
CALL `sp_sfjz_del_flag_backfill`('sys_workflow_message', 'message_id');
CALL `sp_sfjz_del_flag_backfill`('sys_workflow_message_recipient', 'recipient_id');
CALL `sp_sfjz_del_flag_backfill`('sf_component_plan', 'plan_id');
CALL `sp_sfjz_del_flag_backfill`('sf_component_plan_detail', 'detail_id');
CALL `sp_sfjz_del_flag_backfill`('sf_dispatch_plan', 'plan_id');
CALL `sp_sfjz_del_flag_backfill`('sf_dispatch_plan_detail', 'detail_id');
CALL `sp_sfjz_del_flag_backfill`('sf_dispatch_import_log', 'log_id');
CALL `sp_sfjz_del_flag_backfill`('sf_supervision_agreement', 'agreement_id');
CALL `sp_sfjz_del_flag_backfill`('sf_cnnc_quality_plan_change', 'change_id');
CALL `sp_sfjz_del_flag_backfill`('sf_internal_witness_plan', 'plan_id');
CALL `sp_sfjz_del_flag_backfill`('sf_witness_notice', 'notice_id');
CALL `sp_sfjz_del_flag_backfill`('sf_nuclear_quality_plan', 'plan_id');
CALL `sp_sfjz_del_flag_backfill`('sf_quality_monitor_release', 'release_id');
CALL `sp_sfjz_del_flag_backfill`('sf_rca_report', 'report_id');
CALL `sp_sfjz_del_flag_backfill`('sf_work_contact', 'contact_id');
CALL `sp_sfjz_del_flag_backfill`('sf_work_contact_dqt_source', 'relation_id');
CALL `sp_sfjz_del_flag_backfill`('sf_dqt_upload_record', 'upload_id');
CALL `sp_sfjz_del_flag_backfill`('sf_kb_document', 'document_id');
CALL `sp_sfjz_del_flag_backfill`('sf_kb_document_revision', 'revision_id');
CALL `sp_sfjz_del_flag_backfill`('sf_kb_attachment', 'attachment_id');
CALL `sp_sfjz_del_flag_backfill`('sf_kb_document_tag', 'tag_id');
CALL `sp_sfjz_del_flag_backfill`('sf_witness_point_template', 'template_id');
CALL `sp_sfjz_del_flag_backfill`('sf_work_area_staff', 'config_id');

-- 3. 唯一键纳入 del_flag，允许同一业务键保留多条已删除历史。
CALL `sp_sfjz_del_flag_unique`('sys_dict_type', 'dict_type', '`dict_type`, `del_flag`');
CALL `sp_sfjz_del_flag_unique`('sf_dict_type', 'uk_sf_dict_type_type', '`dict_type`, `del_flag`');
CALL `sp_sfjz_del_flag_unique`('sys_form_code', 'uk_sys_form_code_rule_code', '`rule_code`, `del_flag`');
CALL `sp_sfjz_del_flag_unique`('sys_workflow_config', 'uk_sys_workflow_config_flow_code', '`flow_code`, `del_flag`');
CALL `sp_sfjz_del_flag_unique`('sys_workflow_instance', 'uk_sys_workflow_instance_business', '`form_key`, `business_id`, `del_flag`');
CALL `sp_sfjz_del_flag_unique`('sf_component_plan', 'uk_sf_component_plan_month', '`plan_month`, `del_flag`');
CALL `sp_sfjz_del_flag_unique`('sf_component_plan_detail', 'uk_sf_cpd_unique', '`plan_id`, `job_no`, `ref_drawing_no`, `component_name`, `process_name`, `start_date`, `del_flag`');
CALL `sp_sfjz_del_flag_unique`('sf_cnnc_quality_plan_change', 'uk_sf_cqpc_change_no', '`change_no`, `del_flag`');
CALL `sp_sfjz_del_flag_unique`('sf_quality_monitor_release', 'uk_quality_monitor_release_no', '`release_no`, `del_flag`');
CALL `sp_sfjz_del_flag_unique`('sf_rca_report', 'uk_rca_report_no', '`report_no`, `del_flag`');
CALL `sp_sfjz_del_flag_unique`('sf_work_contact', 'uk_sf_work_contact_no', '`contact_no`, `del_flag`');
CALL `sp_sfjz_del_flag_unique`('sf_kb_document', 'uk_sf_kb_document_no', '`document_no`, `del_flag`');
CALL `sp_sfjz_del_flag_unique`('sf_witness_point_template', 'uk_sf_wpt_match', '`product_type`, `work_area`, `component_name`, `plan_process`, `del_flag`');
CALL `sp_sfjz_del_flag_unique`('sf_work_area_staff', 'uk_sf_work_area_staff_area', '`work_area`, `del_flag`');

DROP PROCEDURE IF EXISTS `sp_sfjz_del_flag_unique`;
DROP PROCEDURE IF EXISTS `sp_sfjz_del_flag_backfill`;
DROP PROCEDURE IF EXISTS `sp_sfjz_del_flag_column`;
DROP PROCEDURE IF EXISTS `sp_sfjz_del_flag_exec`;
