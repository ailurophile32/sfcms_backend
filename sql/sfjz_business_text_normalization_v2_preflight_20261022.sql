-- 业务文本规范化第二批预检（MySQL 8.0）；本文件只创建辅助函数并查询，不更新业务数据。
-- 汇总结果 migration_status 全部为 PASS 后，才可执行 sfjz_business_text_normalization_v2_upgrade_20261022.sql。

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

DROP TEMPORARY TABLE IF EXISTS sf_business_text_v2_preflight_changes;
CREATE TEMPORARY TABLE sf_business_text_v2_preflight_changes (
    table_name varchar(64) NOT NULL,
    column_name varchar(64) NOT NULL,
    normalize_mode varchar(10) NOT NULL,
    changed_cells bigint NOT NULL,
    PRIMARY KEY (table_name, column_name)
);

DELIMITER $$
DROP PROCEDURE IF EXISTS sf_collect_business_text_v2_changes$$
CREATE PROCEDURE sf_collect_business_text_v2_changes()
BEGIN
    DECLARE finished int DEFAULT 0;
    DECLARE current_table varchar(64);
    DECLARE current_column varchar(64);
    DECLARE current_mode varchar(10);
    DECLARE fields CURSOR FOR
        SELECT table_name, column_name, normalize_mode
        FROM sf_business_text_normalization_fields ORDER BY table_name, column_name;
    DECLARE CONTINUE HANDLER FOR NOT FOUND SET finished = 1;

    OPEN fields;
    field_loop: LOOP
        FETCH fields INTO current_table, current_column, current_mode;
        IF finished = 1 THEN LEAVE field_loop; END IF;
        SET @normalizer := IF(current_mode = 'COMPACT',
            'sf_business_text_normalize_compact', 'sf_business_text_normalize_text');
        SET @count_sql := CONCAT(
            'INSERT INTO sf_business_text_v2_preflight_changes ',
            'SELECT ''', current_table, ''',''', current_column, ''',''', current_mode, ''',COUNT(*) ',
            'FROM `', current_table, '` WHERE `', current_column, '` IS NOT NULL ',
            'AND BINARY `', current_column, '` <> BINARY ', @normalizer, '(`', current_column, '`)');
        PREPARE count_statement FROM @count_sql;
        EXECUTE count_statement;
        DEALLOCATE PREPARE count_statement;
    END LOOP;
    CLOSE fields;
END$$
CALL sf_collect_business_text_v2_changes()$$
DROP PROCEDURE IF EXISTS sf_collect_business_text_v2_changes$$
DELIMITER ;

-- 逐列待改单元格数；列不存在的部署批次不会出现在结果中。
SELECT table_name, column_name, normalize_mode, changed_cells
FROM sf_business_text_v2_preflight_changes
ORDER BY table_name, column_name;

-- 固定输出摘要：只统计规范化后才出现的碰撞，原值完全相同的历史重复不阻断。
SELECT scope_name, blocking_collision_groups,
       IF(blocking_collision_groups = 0, 'PASS', 'BLOCK') migration_status
FROM (
    SELECT '归档包工号' scope_name, (SELECT COUNT(*) FROM (
        SELECT 1 FROM sf_document_archive_package
        GROUP BY sf_business_text_normalize_compact(job_no), del_flag HAVING COUNT(*) > 1
    ) collisions) blocking_collision_groups
    UNION ALL
    SELECT '见证通知单号', (SELECT COUNT(*) FROM (
        SELECT 1 FROM sf_witness_notice WHERE del_flag='0'
        GROUP BY sf_business_text_normalize_compact(notice_no) HAVING COUNT(DISTINCT HEX(notice_no)) > 1
    ) collisions)
    UNION ALL
    SELECT '核质保计划项目编号版次', (SELECT COUNT(*) FROM (
        SELECT 1 FROM sf_nuclear_quality_plan WHERE del_flag='0'
        GROUP BY sf_business_text_normalize_text(project_name), plan_no, revision
        HAVING COUNT(DISTINCT HEX(project_name)) > 1
    ) collisions)
    UNION ALL
    SELECT '角色名称', (SELECT COUNT(*) FROM (
        SELECT 1 FROM sys_role WHERE del_flag='0'
        GROUP BY sf_business_text_normalize_text(role_name) HAVING COUNT(DISTINCT HEX(role_name)) > 1
    ) collisions)
    UNION ALL
    SELECT '同级部门名称', (SELECT COUNT(*) FROM (
        SELECT 1 FROM sys_dept WHERE del_flag='0'
        GROUP BY parent_id, sf_business_text_normalize_text(dept_name) HAVING COUNT(DISTINCT HEX(dept_name)) > 1
    ) collisions)
) summary;

-- BLOCK 明细：以下任一结果集非空时禁止执行升级，需先人工合并或改名。
SELECT 'BLOCK' result_type, '归档包工号' scope, sf_business_text_normalize_compact(job_no) job_no, del_flag,
       COUNT(*) collision_count, GROUP_CONCAT(package_id ORDER BY package_id) ids
FROM sf_document_archive_package
GROUP BY sf_business_text_normalize_compact(job_no), del_flag HAVING COUNT(*) > 1;

SELECT 'BLOCK' result_type, '见证通知单号' scope, sf_business_text_normalize_compact(notice_no) notice_no,
       COUNT(*) collision_count, GROUP_CONCAT(notice_id ORDER BY notice_id) ids
FROM sf_witness_notice WHERE del_flag='0'
GROUP BY sf_business_text_normalize_compact(notice_no) HAVING COUNT(DISTINCT HEX(notice_no)) > 1;

SELECT 'BLOCK' result_type, '核质保计划项目编号版次' scope,
       sf_business_text_normalize_text(project_name) project_name, plan_no, revision,
       COUNT(*) collision_count, GROUP_CONCAT(plan_id ORDER BY plan_id) ids
FROM sf_nuclear_quality_plan WHERE del_flag='0'
GROUP BY sf_business_text_normalize_text(project_name), plan_no, revision
HAVING COUNT(DISTINCT HEX(project_name)) > 1;

SELECT 'BLOCK' result_type, '角色名称' scope, sf_business_text_normalize_text(role_name) role_name,
       COUNT(*) collision_count, GROUP_CONCAT(role_id ORDER BY role_id) ids
FROM sys_role WHERE del_flag='0'
GROUP BY sf_business_text_normalize_text(role_name) HAVING COUNT(DISTINCT HEX(role_name)) > 1;

SELECT 'BLOCK' result_type, '同级部门名称' scope, parent_id, sf_business_text_normalize_text(dept_name) dept_name,
       COUNT(*) collision_count, GROUP_CONCAT(dept_id ORDER BY dept_id) ids
FROM sys_dept WHERE del_flag='0'
GROUP BY parent_id, sf_business_text_normalize_text(dept_name) HAVING COUNT(DISTINCT HEX(dept_name)) > 1;

DROP TEMPORARY TABLE sf_business_text_v2_preflight_changes;
DROP TEMPORARY TABLE sf_business_text_normalization_fields;
