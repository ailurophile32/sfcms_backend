-- 业务文本符号规范化第二批（MySQL 8.0）：补齐 v1 未覆盖的跨菜单快照字段和下拉搜索涉及的系统名称字段。
-- 背景：v1 已规范化见证计划、协议、模板等来源表；通知单、归档包、知识库、核质保计划、质量计划变更
--       中从这些来源带出的字段仍是旧值，导致按文本关联（如归档候选按工号排除）和下拉搜索对不上。
-- 执行前提：v1 已执行；停写窗口内执行；先运行同目录 v2 preflight 脚本并处理全部 BLOCK 碰撞。
-- 安全边界：不处理登录名、密码、令牌、URL、邮箱、路径、文件名、JSON/XML、富文本正文和外部原始报文。
-- 回滚：sfjz_business_text_normalization_v2_rollback_20261022.sql。

DELIMITER $$

-- 与 v1 保持同一实现；重复创建保证单独在新库执行时也可用。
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

-- 复用 v1 备份表；v1 回滚窗口内该表已存在，这里仅兜底创建。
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

SET @sf_text_batch := '20261022_business_text_v2';

DROP TEMPORARY TABLE IF EXISTS sf_business_text_normalization_fields;
CREATE TEMPORARY TABLE sf_business_text_normalization_fields (
    table_name varchar(64) NOT NULL,
    pk_name varchar(64) NOT NULL,
    column_name varchar(64) NOT NULL,
    normalize_mode enum('TEXT', 'COMPACT') NOT NULL,
    PRIMARY KEY (table_name, column_name)
);

-- 模式与 BusinessTextNormalizer.resolveMode 按 Java 字段名推断的结果一致，避免迁移后再次保存时值又变化。
INSERT INTO sf_business_text_normalization_fields (table_name, pk_name, column_name, normalize_mode)
SELECT requested.table_name, requested.pk_name, requested.column_name, requested.normalize_mode
FROM (
    SELECT 'sf_witness_notice' table_name, 'notice_id' pk_name, 'notice_no' column_name, 'COMPACT' normalize_mode UNION ALL
    SELECT 'sf_witness_notice','notice_id','job_no','COMPACT' UNION ALL
    SELECT 'sf_witness_notice','notice_id','serial_no','COMPACT' UNION ALL
    SELECT 'sf_witness_notice','notice_id','product_type','COMPACT' UNION ALL
    SELECT 'sf_witness_notice','notice_id','component_name','COMPACT' UNION ALL
    SELECT 'sf_witness_notice','notice_id','plan_process','COMPACT' UNION ALL
    SELECT 'sf_witness_notice','notice_id','witness_point','COMPACT' UNION ALL
    SELECT 'sf_witness_notice','notice_id','work_area','COMPACT' UNION ALL
    SELECT 'sf_witness_notice','notice_id','project_name','TEXT' UNION ALL
    SELECT 'sf_witness_notice','notice_id','supplier_name','TEXT' UNION ALL
    SELECT 'sf_nuclear_quality_plan','plan_id','product_type','COMPACT' UNION ALL
    SELECT 'sf_nuclear_quality_plan','plan_id','project_name','TEXT' UNION ALL
    SELECT 'sf_kb_document','document_id','job_no','COMPACT' UNION ALL
    SELECT 'sf_kb_document','document_id','product_type','COMPACT' UNION ALL
    SELECT 'sf_kb_document','document_id','component_name','COMPACT' UNION ALL
    SELECT 'sf_kb_document','document_id','ncr_no','COMPACT' UNION ALL
    SELECT 'sf_kb_document','document_id','witness_point','COMPACT' UNION ALL
    SELECT 'sf_kb_document','document_id','work_area','COMPACT' UNION ALL
    SELECT 'sf_kb_document','document_id','dept_name','TEXT' UNION ALL
    SELECT 'sf_document_archive_package','package_id','job_no','COMPACT' UNION ALL
    SELECT 'sf_document_archive_package','package_id','component_name','COMPACT' UNION ALL
    SELECT 'sf_document_archive_package','package_id','equipment_type','COMPACT' UNION ALL
    SELECT 'sf_document_archive_package','package_id','project_name','TEXT' UNION ALL
    SELECT 'sf_document_archive_point','point_id','witness_point_name','COMPACT' UNION ALL
    SELECT 'sf_document_archive_point','point_id','plan_process','COMPACT' UNION ALL
    SELECT 'sf_document_archive_point','point_id','source_point_name','TEXT' UNION ALL
    SELECT 'sf_cnnc_quality_plan_change','change_id','contract_no','COMPACT' UNION ALL
    SELECT 'sf_cnnc_quality_plan_change','change_id','quality_plan_no','COMPACT' UNION ALL
    SELECT 'sf_cnnc_quality_plan_change','change_id','part_name','COMPACT' UNION ALL
    SELECT 'sf_cnnc_quality_plan_change','change_id','quality_plan_name','TEXT' UNION ALL
    SELECT 'sf_cnnc_quality_plan_change','change_id','supplier_name','TEXT' UNION ALL
    SELECT 'sf_cnnc_quality_plan_change','change_id','equipment_name','TEXT' UNION ALL
    SELECT 'sys_user','user_id','nick_name','TEXT' UNION ALL
    SELECT 'sys_user','user_id','external_company','TEXT' UNION ALL
    SELECT 'sys_user','user_id','external_dept','TEXT' UNION ALL
    SELECT 'sys_role','role_id','role_name','TEXT' UNION ALL
    SELECT 'sys_dept','dept_id','dept_name','TEXT'
) requested
JOIN information_schema.columns existing
  ON existing.table_schema = DATABASE()
 AND existing.table_name = requested.table_name
 AND existing.column_name = requested.column_name
 AND existing.data_type IN ('char', 'varchar', 'tinytext', 'text', 'mediumtext', 'longtext');

DELIMITER $$

-- 只阻断"规范化后才出现"的碰撞：原值已完全相同的历史重复不在本次迁移职责内。
DROP PROCEDURE IF EXISTS sf_assert_business_text_v2_no_collision$$
CREATE PROCEDURE sf_assert_business_text_v2_no_collision(IN requested_batch varchar(64))
BEGIN
    IF EXISTS (SELECT 1 FROM sf_business_text_normalization_backup WHERE batch_id=requested_batch)
    THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '迁移批次已存在备份记录，禁止使用相同批次重复执行'; END IF;
    IF EXISTS (
        SELECT 1 FROM sf_document_archive_package
        GROUP BY sf_business_text_normalize_compact(job_no), del_flag
        HAVING COUNT(*) > 1
    ) THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '归档包规范化后工号唯一键冲突，已停止'; END IF;
    IF EXISTS (
        SELECT 1 FROM sf_witness_notice WHERE del_flag='0'
        GROUP BY sf_business_text_normalize_compact(notice_no)
        HAVING COUNT(DISTINCT HEX(notice_no)) > 1
    ) THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '见证通知单规范化后通知单号冲突，已停止'; END IF;
    IF EXISTS (
        SELECT 1 FROM sf_nuclear_quality_plan WHERE del_flag='0'
        GROUP BY sf_business_text_normalize_text(project_name), plan_no, revision
        HAVING COUNT(DISTINCT HEX(project_name)) > 1
    ) THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '核质保计划规范化后项目编号版次冲突，已停止'; END IF;
    IF EXISTS (
        SELECT 1 FROM sys_role WHERE del_flag='0'
        GROUP BY sf_business_text_normalize_text(role_name)
        HAVING COUNT(DISTINCT HEX(role_name)) > 1
    ) THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '角色规范化后角色名称冲突，已停止'; END IF;
    IF EXISTS (
        SELECT 1 FROM sys_dept WHERE del_flag='0'
        GROUP BY parent_id, sf_business_text_normalize_text(dept_name)
        HAVING COUNT(DISTINCT HEX(dept_name)) > 1
    ) THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '部门规范化后同级部门名称冲突，已停止'; END IF;
END$$

DROP PROCEDURE IF EXISTS sf_apply_business_text_v2_normalization$$
CREATE PROCEDURE sf_apply_business_text_v2_normalization(IN requested_batch varchar(64))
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

DROP PROCEDURE IF EXISTS sf_run_business_text_v2_normalization$$
CREATE PROCEDURE sf_run_business_text_v2_normalization(IN requested_batch varchar(64))
BEGIN
    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        RESIGNAL;
    END;

    START TRANSACTION;
    CALL sf_apply_business_text_v2_normalization(requested_batch);
    COMMIT;
END$$

DELIMITER ;

CALL sf_assert_business_text_v2_no_collision(@sf_text_batch);
CALL sf_run_business_text_v2_normalization(@sf_text_batch);

DROP PROCEDURE sf_run_business_text_v2_normalization;
DROP PROCEDURE sf_apply_business_text_v2_normalization;
DROP PROCEDURE sf_assert_business_text_v2_no_collision;
DROP TEMPORARY TABLE sf_business_text_normalization_fields;

SELECT table_name, column_name, COUNT(*) changed_cells
FROM sf_business_text_normalization_backup
WHERE batch_id=@sf_text_batch
GROUP BY table_name, column_name ORDER BY table_name, column_name;
