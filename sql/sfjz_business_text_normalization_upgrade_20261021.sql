-- 全系统业务文本符号规范化（MySQL 8.0）。
-- 执行前提：停写窗口内执行；先运行同目录 preflight 脚本并处理全部 BLOCK 碰撞。
-- 安全边界：不处理密码、令牌、URL、邮箱、路径、文件名、JSON/XML、富文本和外部原始报文。

DELIMITER $$

DROP FUNCTION IF EXISTS sf_business_text_normalize_text$$
CREATE FUNCTION sf_business_text_normalize_text(input_value LONGTEXT)
RETURNS LONGTEXT DETERMINISTIC
BEGIN
    DECLARE value LONGTEXT;
    IF input_value IS NULL THEN RETURN NULL; END IF;
    SET value = input_value;
    SET value = REPLACE(value, '　', ' ');
    SET value = REPLACE(value, '，', ',');
    SET value = REPLACE(value, '。', '.');
    SET value = REPLACE(value, '、', ',');
    SET value = REPLACE(value, '：', ':');
    SET value = REPLACE(value, '；', ';');
    SET value = REPLACE(value, '！', '!');
    SET value = REPLACE(value, '？', '?');
    SET value = REPLACE(value, '（', '(');
    SET value = REPLACE(value, '）', ')');
    SET value = REPLACE(value, '【', '[');
    SET value = REPLACE(value, '】', ']');
    SET value = REPLACE(value, '〔', '[');
    SET value = REPLACE(value, '〕', ']');
    SET value = REPLACE(value, '〖', '[');
    SET value = REPLACE(value, '〗', ']');
    SET value = REPLACE(value, '《', '<');
    SET value = REPLACE(value, '》', '>');
    SET value = REPLACE(value, '〈', '<');
    SET value = REPLACE(value, '〉', '>');
    SET value = REPLACE(value, '“', '"');
    SET value = REPLACE(value, '”', '"');
    SET value = REPLACE(value, '「', '"');
    SET value = REPLACE(value, '」', '"');
    SET value = REPLACE(value, '‘', CHAR(39));
    SET value = REPLACE(value, '’', CHAR(39));
    SET value = REPLACE(value, '『', CHAR(39));
    SET value = REPLACE(value, '』', CHAR(39));
    SET value = REPLACE(value, '—', '-');
    SET value = REPLACE(value, '–', '-');
    SET value = REPLACE(value, '―', '-');
    SET value = REPLACE(value, '…', '...');
    SET value = REPLACE(value, '［', '[');
    SET value = REPLACE(value, '］', ']');
    SET value = REPLACE(value, '｛', '{');
    SET value = REPLACE(value, '｝', '}');
    SET value = REPLACE(value, '／', '/');
    SET value = REPLACE(value, '＼', CHAR(92));
    SET value = REPLACE(value, '＋', '+');
    SET value = REPLACE(value, '＝', '=');
    SET value = REPLACE(value, '＠', '@');
    SET value = REPLACE(value, '＃', '#');
    SET value = REPLACE(value, '％', '%');
    SET value = REPLACE(value, '＆', '&');
    SET value = REPLACE(value, '＊', '*');
    SET value = REPLACE(value, '｜', '|');
    SET value = REPLACE(value, '～', '~');
    RETURN TRIM(value);
END$$

DROP FUNCTION IF EXISTS sf_business_text_normalize_compact$$
CREATE FUNCTION sf_business_text_normalize_compact(input_value LONGTEXT)
RETURNS LONGTEXT DETERMINISTIC
BEGIN
    IF input_value IS NULL THEN RETURN NULL; END IF;
    RETURN REGEXP_REPLACE(sf_business_text_normalize_text(input_value), '[[:space:]　]+', '');
END$$

DELIMITER ;

CREATE TABLE IF NOT EXISTS sf_business_text_normalization_backup (
    batch_id varchar(64) NOT NULL,
    table_name varchar(64) NOT NULL,
    pk_name varchar(64) NOT NULL,
    pk_value varchar(128) NOT NULL,
    column_name varchar(64) NOT NULL,
    old_value longtext NULL,
    new_value longtext NULL,
    backed_up_at datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (batch_id, table_name, pk_value, column_name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='业务文本规范化逐字段回滚备份';

SET @sf_text_batch := '20261021_business_text_v1';

DROP TEMPORARY TABLE IF EXISTS sf_business_text_normalization_fields;
CREATE TEMPORARY TABLE sf_business_text_normalization_fields (
    table_name varchar(64) NOT NULL,
    pk_name varchar(64) NOT NULL,
    column_name varchar(64) NOT NULL,
    normalize_mode enum('TEXT', 'COMPACT') NOT NULL,
    PRIMARY KEY (table_name, column_name)
);

-- 候选列先与 information_schema 求交集，兼容不同部署批次尚未创建的业务表。
INSERT INTO sf_business_text_normalization_fields (table_name, pk_name, column_name, normalize_mode)
SELECT requested.table_name, requested.pk_name, requested.column_name, requested.normalize_mode
FROM (
    SELECT 'sf_supervision_agreement' table_name, 'agreement_id' pk_name, 'factory_job_no_capacity' column_name, 'COMPACT' normalize_mode UNION ALL
    SELECT 'sf_supervision_agreement','agreement_id','product_type','COMPACT' UNION ALL
    SELECT 'sf_supervision_agreement','agreement_id','project_name','TEXT' UNION ALL
    SELECT 'sf_supervision_agreement','agreement_id','supervisors','TEXT' UNION ALL
    SELECT 'sf_supervision_agreement','agreement_id','owner_names','TEXT' UNION ALL
    SELECT 'sf_supervision_agreement','agreement_id','focus_content','TEXT' UNION ALL
    SELECT 'sf_supervision_agreement','agreement_id','remark','TEXT' UNION ALL
    SELECT 'sf_component_plan_detail','detail_id','job_no','COMPACT' UNION ALL
    SELECT 'sf_component_plan_detail','detail_id','product_type','COMPACT' UNION ALL
    SELECT 'sf_component_plan_detail','detail_id','ref_drawing_no','COMPACT' UNION ALL
    SELECT 'sf_component_plan_detail','detail_id','component_name','COMPACT' UNION ALL
    SELECT 'sf_component_plan_detail','detail_id','process_name','COMPACT' UNION ALL
    SELECT 'sf_component_plan_detail','detail_id','work_area','COMPACT' UNION ALL
    SELECT 'sf_component_plan_detail','detail_id','remark','TEXT' UNION ALL
    SELECT 'sf_dispatch_plan','plan_id','meeting_title','TEXT' UNION ALL
    SELECT 'sf_dispatch_plan','plan_id','remark','TEXT' UNION ALL
    SELECT 'sf_dispatch_plan_detail','detail_id','job_no','COMPACT' UNION ALL
    SELECT 'sf_dispatch_plan_detail','detail_id','product_type','COMPACT' UNION ALL
    SELECT 'sf_dispatch_plan_detail','detail_id','production_line','COMPACT' UNION ALL
    SELECT 'sf_dispatch_plan_detail','detail_id','process_name','COMPACT' UNION ALL
    SELECT 'sf_dispatch_plan_detail','detail_id','work_area','COMPACT' UNION ALL
    SELECT 'sf_dispatch_plan_detail','detail_id','remark','TEXT' UNION ALL
    SELECT 'sf_witness_point_template','template_id','product_type','COMPACT' UNION ALL
    SELECT 'sf_witness_point_template','template_id','work_area_name','COMPACT' UNION ALL
    SELECT 'sf_witness_point_template','template_id','component_name','COMPACT' UNION ALL
    SELECT 'sf_witness_point_template','template_id','witness_point_name','COMPACT' UNION ALL
    SELECT 'sf_witness_point_template','template_id','plan_process_name','COMPACT' UNION ALL
    SELECT 'sf_witness_point_template','template_id','remark','TEXT' UNION ALL
    SELECT 'sf_internal_witness_plan','plan_id','job_no','COMPACT' UNION ALL
    SELECT 'sf_internal_witness_plan','plan_id','project_name','TEXT' UNION ALL
    SELECT 'sf_internal_witness_plan','plan_id','product_type','COMPACT' UNION ALL
    SELECT 'sf_internal_witness_plan','plan_id','component_name','COMPACT' UNION ALL
    SELECT 'sf_internal_witness_plan','plan_id','plan_process_name','COMPACT' UNION ALL
    SELECT 'sf_internal_witness_plan','plan_id','witness_point_name','COMPACT' UNION ALL
    SELECT 'sf_internal_witness_plan','plan_id','source_point_name','COMPACT' UNION ALL
    SELECT 'sf_internal_witness_plan','plan_id','work_area_name','COMPACT' UNION ALL
    SELECT 'sf_internal_witness_plan','plan_id','owner_name','TEXT' UNION ALL
    SELECT 'sf_internal_witness_plan','plan_id','reason','TEXT' UNION ALL
    SELECT 'sf_internal_witness_plan','plan_id','serial_no','COMPACT' UNION ALL
    SELECT 'sf_internal_witness_plan','plan_id','ncr_no','COMPACT' UNION ALL
    SELECT 'sf_internal_witness_plan','plan_id','linked_notice_no','COMPACT' UNION ALL
    SELECT 'sf_internal_witness_plan','plan_id','linked_work_order_no','COMPACT' UNION ALL
    SELECT 'sf_internal_witness_plan','plan_id','remark','TEXT' UNION ALL
    SELECT 'sf_supplier_witness_plan','plan_id','job_no','COMPACT' UNION ALL
    SELECT 'sf_supplier_witness_plan','plan_id','project_name','TEXT' UNION ALL
    SELECT 'sf_supplier_witness_plan','plan_id','component_name','COMPACT' UNION ALL
    SELECT 'sf_supplier_witness_plan','plan_id','plan_process','COMPACT' UNION ALL
    SELECT 'sf_supplier_witness_plan','plan_id','witness_point','COMPACT' UNION ALL
    SELECT 'sf_supplier_witness_plan','plan_id','owner_name','TEXT' UNION ALL
    SELECT 'sf_supplier_witness_plan','plan_id','supplier_name','TEXT' UNION ALL
    SELECT 'sf_supplier_witness_plan','plan_id','supplier_contact','TEXT' UNION ALL
    SELECT 'sf_supplier_witness_plan','plan_id','supervision_unit','TEXT' UNION ALL
    SELECT 'sf_supplier_witness_plan','plan_id','supervision_representative','TEXT' UNION ALL
    SELECT 'sf_supplier_witness_plan','plan_id','purchase_owner_name','TEXT' UNION ALL
    SELECT 'sf_supplier_witness_plan','plan_id','exception_note','TEXT' UNION ALL
    SELECT 'sf_supplier_witness_plan','plan_id','remark','TEXT' UNION ALL
    SELECT 'sf_dict_data','dict_code','dict_label','TEXT' UNION ALL
    SELECT 'sf_dict_data','dict_code','remark','TEXT' UNION ALL
    SELECT 'sf_work_area_staff','config_id','work_area','COMPACT' UNION ALL
    SELECT 'sf_work_contact','contact_id','contact_no','COMPACT' UNION ALL
    SELECT 'sf_work_contact','contact_id','subject','TEXT' UNION ALL
    SELECT 'sf_work_contact','contact_id','job_no','COMPACT' UNION ALL
    SELECT 'sf_work_contact','contact_id','project_name','TEXT' UNION ALL
    SELECT 'sf_work_contact','contact_id','factory_ncr_no','COMPACT' UNION ALL
    SELECT 'sf_work_contact','contact_id','supervision_opinion','TEXT' UNION ALL
    SELECT 'sf_work_contact','contact_id','remark','TEXT' UNION ALL
    SELECT 'sf_quality_monitor_release','release_id','release_no','COMPACT' UNION ALL
    SELECT 'sf_quality_monitor_release','release_id','project_name','TEXT' UNION ALL
    SELECT 'sf_quality_monitor_release','release_id','contract_no','COMPACT' UNION ALL
    SELECT 'sf_quality_monitor_release','release_id','purchase_package_no','COMPACT' UNION ALL
    SELECT 'sf_quality_monitor_release','release_id','box_no','COMPACT' UNION ALL
    SELECT 'sf_quality_monitor_release','release_id','supplier','TEXT' UNION ALL
    SELECT 'sf_quality_monitor_release','release_id','manufacturer','TEXT' UNION ALL
    SELECT 'sf_quality_monitor_release','release_id','initiator','TEXT' UNION ALL
    SELECT 'sf_quality_monitor_release','release_id','release_conclusion','TEXT' UNION ALL
    SELECT 'sf_quality_monitor_release','release_id','remark','TEXT' UNION ALL
    SELECT 'sf_rca_report','report_id','report_no','COMPACT' UNION ALL
    SELECT 'sf_rca_report','report_id','job_no','COMPACT' UNION ALL
    SELECT 'sf_rca_report','report_id','component_name','COMPACT' UNION ALL
    SELECT 'sf_rca_report','report_id','product_type','COMPACT' UNION ALL
    SELECT 'sf_rca_report','report_id','ncr_no','COMPACT' UNION ALL
    SELECT 'sf_rca_report','report_id','work_contact_no','COMPACT' UNION ALL
    SELECT 'sf_rca_report','report_id','process_name','COMPACT' UNION ALL
    SELECT 'sf_rca_report','report_id','witness_point_name','COMPACT' UNION ALL
    SELECT 'sf_rca_report','report_id','project_name','TEXT' UNION ALL
    SELECT 'sf_rca_report','report_id','compiler_user_name','TEXT' UNION ALL
    SELECT 'sf_rca_report','report_id','problem_description','TEXT' UNION ALL
    SELECT 'sf_rca_report','report_id','remark','TEXT'
) requested
JOIN information_schema.columns existing
  ON existing.table_schema = DATABASE()
 AND existing.table_name = requested.table_name
 AND existing.column_name = requested.column_name
 AND existing.data_type IN ('char', 'varchar', 'tinytext', 'text', 'mediumtext', 'longtext');

-- 每个规范化业务键组只保留一条标准 active_key；同组其余确认重复继续保留原加盐键。
DROP TEMPORARY TABLE IF EXISTS sf_internal_active_key_targets;
CREATE TEMPORARY TABLE sf_internal_active_key_targets (
    plan_id bigint NOT NULL PRIMARY KEY,
    old_active_key char(64) NULL,
    new_active_key char(64) NULL,
    duplicate_rank int NOT NULL,
    duplicate_count int NOT NULL
);
INSERT INTO sf_internal_active_key_targets
SELECT plan_id, active_key,
       IF(duplicate_rank = 1, canonical_key, active_key), duplicate_rank, duplicate_count
FROM (
    SELECT keyed.*,
           ROW_NUMBER() OVER (PARTITION BY job_key, process_key, component_key, point_key
                              ORDER BY (active_key <=> canonical_key) DESC, plan_id) duplicate_rank,
           COUNT(*) OVER (PARTITION BY job_key, process_key, component_key, point_key) duplicate_count
    FROM (
        SELECT plan_id, active_key,
               sf_business_text_normalize_compact(job_no) job_key,
               sf_business_text_normalize_compact(plan_process_value) process_key,
               sf_business_text_normalize_compact(component_name) component_key,
               sf_business_text_normalize_compact(witness_point_value) point_key,
               SHA2(CONCAT(
                   LOWER(IFNULL(sf_business_text_normalize_compact(job_no), '')), CHAR(31),
                   LOWER(IFNULL(sf_business_text_normalize_compact(plan_process_value), '')), CHAR(31),
                   LOWER(IFNULL(sf_business_text_normalize_compact(component_name), '')), CHAR(31),
                   LOWER(IFNULL(sf_business_text_normalize_compact(witness_point_value), ''))), 256) canonical_key
        FROM sf_internal_witness_plan WHERE del_flag='0'
    ) keyed
) ranked;

DROP TEMPORARY TABLE IF EXISTS sf_supplier_active_key_targets;
CREATE TEMPORARY TABLE sf_supplier_active_key_targets (
    plan_id bigint NOT NULL PRIMARY KEY,
    old_active_key char(64) NULL,
    new_active_key char(64) NULL,
    duplicate_rank int NOT NULL,
    duplicate_count int NOT NULL
);
INSERT INTO sf_supplier_active_key_targets
SELECT plan_id, active_key,
       IF(duplicate_rank = 1, canonical_key, active_key), duplicate_rank, duplicate_count
FROM (
    SELECT keyed.*,
           ROW_NUMBER() OVER (PARTITION BY job_key, process_key, component_key, point_key
                              ORDER BY (active_key <=> canonical_key) DESC, plan_id) duplicate_rank,
           COUNT(*) OVER (PARTITION BY job_key, process_key, component_key, point_key) duplicate_count
    FROM (
        SELECT plan_id, active_key,
               sf_business_text_normalize_compact(job_no) job_key,
               sf_business_text_normalize_compact(plan_process) process_key,
               sf_business_text_normalize_compact(component_name) component_key,
               sf_business_text_normalize_compact(witness_point) point_key,
               SHA2(CONCAT(
                   LOWER(IFNULL(sf_business_text_normalize_compact(job_no), '')), CHAR(31),
                   LOWER(IFNULL(sf_business_text_normalize_compact(plan_process), '')), CHAR(31),
                   LOWER(IFNULL(sf_business_text_normalize_compact(component_name), '')), CHAR(31),
                   LOWER(IFNULL(sf_business_text_normalize_compact(witness_point), ''))), 256) canonical_key
        FROM sf_supplier_witness_plan WHERE del_flag='0'
    ) keyed
) ranked;

DELIMITER $$

DROP PROCEDURE IF EXISTS sf_assert_business_text_no_collision$$
CREATE PROCEDURE sf_assert_business_text_no_collision(IN requested_batch varchar(64))
BEGIN
    IF EXISTS (SELECT 1 FROM sf_business_text_normalization_backup WHERE batch_id=requested_batch)
    THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '迁移批次已存在备份记录，禁止使用相同批次重复执行'; END IF;
    -- 不同部署批次的监造协议唯一索引不同，必须按实际数据库约束校验。
    IF EXISTS (
        SELECT 1 FROM information_schema.statistics
        WHERE table_schema=DATABASE() AND table_name='sf_supervision_agreement'
          AND non_unique=0
        GROUP BY index_name
        HAVING GROUP_CONCAT(column_name ORDER BY seq_in_index)
               = 'factory_job_no_capacity,project_name,active_unique_flag'
    ) THEN
        IF EXISTS (
            SELECT 1 FROM sf_supervision_agreement WHERE del_flag='0'
            GROUP BY sf_business_text_normalize_compact(factory_job_no_capacity),
                     sf_business_text_normalize_text(project_name)
            HAVING COUNT(*) > 1
        ) THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '监造协议规范化后工号项目唯一键冲突，已停止'; END IF;
    ELSEIF EXISTS (
        SELECT 1 FROM information_schema.statistics
        WHERE table_schema=DATABASE() AND table_name='sf_supervision_agreement'
          AND non_unique=0
        GROUP BY index_name
        HAVING GROUP_CONCAT(column_name ORDER BY seq_in_index)
               = 'factory_job_no_capacity,del_flag'
    ) THEN
        IF EXISTS (
            SELECT 1 FROM sf_supervision_agreement
            GROUP BY sf_business_text_normalize_compact(factory_job_no_capacity), del_flag
            HAVING COUNT(*) > 1
        ) THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '监造协议规范化后工号删除标记唯一键冲突，已停止'; END IF;
    ELSEIF EXISTS (
        SELECT 1 FROM information_schema.statistics
        WHERE table_schema=DATABASE() AND table_name='sf_supervision_agreement'
          AND non_unique=0
        GROUP BY index_name
        HAVING GROUP_CONCAT(column_name ORDER BY seq_in_index) = 'factory_job_no_capacity'
    ) THEN
        IF EXISTS (
            SELECT 1 FROM sf_supervision_agreement
            GROUP BY sf_business_text_normalize_compact(factory_job_no_capacity)
            HAVING COUNT(*) > 1
        ) THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '监造协议规范化后工号唯一键冲突，已停止'; END IF;
    ELSE
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '监造协议唯一索引结构不受支持，已停止';
    END IF;
    IF EXISTS (
        SELECT 1 FROM sf_component_plan_detail
        GROUP BY plan_id, sf_business_text_normalize_compact(job_no),
                 sf_business_text_normalize_compact(ref_drawing_no),
                 sf_business_text_normalize_compact(component_name),
                 sf_business_text_normalize_compact(process_name), start_date, del_flag HAVING COUNT(*) > 1
    ) THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '部套件计划规范化后唯一键冲突，已停止'; END IF;
    IF EXISTS (
        SELECT 1 FROM sf_witness_point_template
        GROUP BY sf_business_text_normalize_compact(product_type), is_nuclear, work_area_value,
                 sf_business_text_normalize_compact(component_name), witness_point_value,
                 plan_process_value, del_flag HAVING COUNT(*) > 1
    ) THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '见证点模板规范化后唯一键冲突，已停止'; END IF;
    IF EXISTS (
        SELECT 1 FROM sf_internal_witness_plan WHERE del_flag = '0'
        GROUP BY sf_business_text_normalize_compact(job_no),
                 sf_business_text_normalize_compact(plan_process_value),
                 sf_business_text_normalize_compact(component_name),
                 sf_business_text_normalize_compact(witness_point_value)
        HAVING COUNT(DISTINCT CONCAT_WS('|',
                   COALESCE(HEX(job_no), '<NULL>'), COALESCE(HEX(plan_process_value), '<NULL>'),
                   COALESCE(HEX(component_name), '<NULL>'), COALESCE(HEX(witness_point_value), '<NULL>'))) > 1
    ) THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '厂内见证计划存在规范化新增碰撞，已停止'; END IF;
    IF EXISTS (
        SELECT 1 FROM sf_supplier_witness_plan WHERE del_flag = '0'
        GROUP BY sf_business_text_normalize_compact(job_no),
                 sf_business_text_normalize_compact(plan_process),
                 sf_business_text_normalize_compact(component_name),
                 sf_business_text_normalize_compact(witness_point)
        HAVING COUNT(DISTINCT CONCAT_WS('|',
                   COALESCE(HEX(job_no), '<NULL>'), COALESCE(HEX(plan_process), '<NULL>'),
                   COALESCE(HEX(component_name), '<NULL>'), COALESCE(HEX(witness_point), '<NULL>'))) > 1
    ) THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '供方见证计划存在规范化新增碰撞，已停止'; END IF;
    IF EXISTS (
        SELECT new_active_key FROM sf_internal_active_key_targets
        WHERE new_active_key IS NOT NULL GROUP BY new_active_key HAVING COUNT(*) > 1
    ) THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '厂内见证计划目标 active_key 不唯一，已停止'; END IF;
    IF EXISTS (
        SELECT new_active_key FROM sf_supplier_active_key_targets
        WHERE new_active_key IS NOT NULL GROUP BY new_active_key HAVING COUNT(*) > 1
    ) THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '供方见证计划目标 active_key 不唯一，已停止'; END IF;
    IF EXISTS (
        SELECT 1 FROM sf_internal_active_key_targets target
        JOIN sf_internal_witness_plan existing
          ON existing.active_key=target.new_active_key AND existing.plan_id<>target.plan_id
        WHERE target.new_active_key IS NOT NULL AND existing.del_flag<>'0'
    ) THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '厂内见证计划目标 active_key 与非活动记录冲突，已停止'; END IF;
    IF EXISTS (
        SELECT 1 FROM sf_supplier_active_key_targets target
        JOIN sf_supplier_witness_plan existing
          ON existing.active_key=target.new_active_key AND existing.plan_id<>target.plan_id
        WHERE target.new_active_key IS NOT NULL AND existing.del_flag<>'0'
    ) THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '供方见证计划目标 active_key 与非活动记录冲突，已停止'; END IF;
    IF (SELECT COUNT(*) FROM sf_internal_active_key_targets)
            <> (SELECT COUNT(*) FROM sf_internal_witness_plan WHERE del_flag='0')
    THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '厂内见证计划 active_key 映射数量不一致，已停止'; END IF;
    IF (SELECT COUNT(*) FROM sf_supplier_active_key_targets)
            <> (SELECT COUNT(*) FROM sf_supplier_witness_plan WHERE del_flag='0')
    THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '供方见证计划 active_key 映射数量不一致，已停止'; END IF;
END$$

DROP PROCEDURE IF EXISTS sf_apply_business_text_normalization$$
CREATE PROCEDURE sf_apply_business_text_normalization(IN requested_batch varchar(64))
BEGIN
    DECLARE finished int DEFAULT 0;
    DECLARE current_table varchar(64);
    DECLARE current_pk varchar(64);
    DECLARE current_column varchar(64);
    DECLARE current_mode varchar(10);
    DECLARE fields CURSOR FOR
        SELECT table_name, pk_name, column_name, normalize_mode
        FROM sf_business_text_normalization_fields ORDER BY table_name, column_name;
    DECLARE CONTINUE HANDLER FOR NOT FOUND SET finished = 1;

    OPEN fields;
    field_loop: LOOP
        FETCH fields INTO current_table, current_pk, current_column, current_mode;
        IF finished = 1 THEN LEAVE field_loop; END IF;
        SET @normalizer := IF(current_mode = 'COMPACT',
            'sf_business_text_normalize_compact', 'sf_business_text_normalize_text');
        SET @backup_sql := CONCAT(
            'INSERT INTO sf_business_text_normalization_backup ',
            '(batch_id,table_name,pk_name,pk_value,column_name,old_value,new_value) ',
            'SELECT ?,''', current_table, ''',''', current_pk, ''',CAST(`', current_pk, '` AS CHAR),''',
            current_column, ''',`', current_column, '`,', @normalizer, '(`', current_column, '`) ',
            'FROM `', current_table, '` WHERE `', current_column, '` IS NOT NULL ',
            'AND BINARY `', current_column, '` <> BINARY ', @normalizer, '(`', current_column, '`)');
        PREPARE backup_statement FROM @backup_sql;
        SET @batch_parameter := requested_batch;
        EXECUTE backup_statement USING @batch_parameter;
        DEALLOCATE PREPARE backup_statement;

        SET @update_sql := CONCAT(
            'UPDATE `', current_table, '` source JOIN sf_business_text_normalization_backup backup ',
            'ON backup.batch_id=? AND backup.table_name=''', current_table,
            ''' AND backup.column_name=''', current_column,
            ''' AND backup.pk_value=CAST(source.`', current_pk, '` AS CHAR) ',
            'SET source.`', current_column, '`=backup.new_value');
        PREPARE update_statement FROM @update_sql;
        EXECUTE update_statement USING @batch_parameter;
        DEALLOCATE PREPARE update_statement;
    END LOOP;
    CLOSE fields;
END$$

DROP PROCEDURE IF EXISTS sf_run_business_text_normalization$$
CREATE PROCEDURE sf_run_business_text_normalization(IN requested_batch varchar(64))
BEGIN
    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        RESIGNAL;
    END;

    START TRANSACTION;
    INSERT INTO sf_business_text_normalization_backup
        (batch_id, table_name, pk_name, pk_value, column_name, old_value, new_value)
    SELECT requested_batch, 'sf_internal_witness_plan', 'plan_id', CAST(plan_id AS CHAR),
           'active_key', old_active_key, new_active_key
    FROM sf_internal_active_key_targets
    WHERE NOT (BINARY old_active_key <=> BINARY new_active_key);

    INSERT INTO sf_business_text_normalization_backup
        (batch_id, table_name, pk_name, pk_value, column_name, old_value, new_value)
    SELECT requested_batch, 'sf_supplier_witness_plan', 'plan_id', CAST(plan_id AS CHAR),
           'active_key', old_active_key, new_active_key
    FROM sf_supplier_active_key_targets
    WHERE NOT (BINARY old_active_key <=> BINARY new_active_key);

    CALL sf_apply_business_text_normalization(requested_batch);

    UPDATE sf_internal_witness_plan plan
    JOIN sf_internal_active_key_targets target ON target.plan_id=plan.plan_id
    SET plan.active_key=target.new_active_key
    WHERE NOT (BINARY plan.active_key <=> BINARY target.new_active_key);

    UPDATE sf_supplier_witness_plan plan
    JOIN sf_supplier_active_key_targets target ON target.plan_id=plan.plan_id
    SET plan.active_key=target.new_active_key
    WHERE NOT (BINARY plan.active_key <=> BINARY target.new_active_key);

    IF EXISTS (
        SELECT 1 FROM sf_internal_witness_plan plan
        JOIN sf_internal_active_key_targets target ON target.plan_id=plan.plan_id
        WHERE NOT (BINARY plan.active_key <=> BINARY target.new_active_key)
    ) THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '厂内见证计划 active_key 更新核对失败'; END IF;
    IF EXISTS (
        SELECT 1 FROM sf_supplier_witness_plan plan
        JOIN sf_supplier_active_key_targets target ON target.plan_id=plan.plan_id
        WHERE NOT (BINARY plan.active_key <=> BINARY target.new_active_key)
    ) THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '供方见证计划 active_key 更新核对失败'; END IF;
    COMMIT;
END$$

DELIMITER ;

SELECT '厂内见证计划' scope,
       COUNT(*) active_rows,
       SUM(NOT (BINARY old_active_key <=> BINARY new_active_key)) active_key_changes,
       SUM(duplicate_rank > 1) preserved_salted_duplicates
FROM sf_internal_active_key_targets
UNION ALL
SELECT '供方见证计划', COUNT(*),
       SUM(NOT (BINARY old_active_key <=> BINARY new_active_key)),
       SUM(duplicate_rank > 1)
FROM sf_supplier_active_key_targets;

CALL sf_assert_business_text_no_collision(@sf_text_batch);
CALL sf_run_business_text_normalization(@sf_text_batch);

DROP PROCEDURE sf_run_business_text_normalization;
DROP PROCEDURE sf_apply_business_text_normalization;
DROP PROCEDURE sf_assert_business_text_no_collision;
DROP TEMPORARY TABLE sf_business_text_normalization_fields;
DROP TEMPORARY TABLE sf_internal_active_key_targets;
DROP TEMPORARY TABLE sf_supplier_active_key_targets;

SELECT table_name, column_name, COUNT(*) changed_cells
FROM sf_business_text_normalization_backup
WHERE batch_id=@sf_text_batch
GROUP BY table_name, column_name ORDER BY table_name, column_name;
