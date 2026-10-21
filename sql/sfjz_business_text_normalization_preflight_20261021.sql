-- 历史业务文本规范化预检（MySQL 8.0）；本文件只创建辅助函数并查询，不更新业务数据。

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

DROP TEMPORARY TABLE IF EXISTS sf_supervision_agreement_normalization_collisions;
CREATE TEMPORARY TABLE sf_supervision_agreement_normalization_collisions (
    unique_layout varchar(64) NOT NULL,
    normalized_job_no longtext NULL,
    normalized_project_name longtext NULL,
    del_flag char(1) NULL,
    collision_count bigint NOT NULL,
    ids longtext NULL
);

DELIMITER $$
DROP PROCEDURE IF EXISTS sf_collect_agreement_normalization_collisions$$
CREATE PROCEDURE sf_collect_agreement_normalization_collisions()
BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.statistics
        WHERE table_schema=DATABASE() AND table_name='sf_supervision_agreement'
          AND non_unique=0
        GROUP BY index_name
        HAVING GROUP_CONCAT(column_name ORDER BY seq_in_index)
               = 'factory_job_no_capacity,project_name,active_unique_flag'
    ) THEN
        INSERT INTO sf_supervision_agreement_normalization_collisions
        SELECT 'JOB_PROJECT_ACTIVE', sf_business_text_normalize_compact(factory_job_no_capacity),
               sf_business_text_normalize_text(project_name), NULL, COUNT(*),
               GROUP_CONCAT(agreement_id ORDER BY agreement_id)
        FROM sf_supervision_agreement
        WHERE del_flag='0'
        GROUP BY sf_business_text_normalize_compact(factory_job_no_capacity),
                 sf_business_text_normalize_text(project_name)
        HAVING COUNT(*) > 1;
    ELSEIF EXISTS (
        SELECT 1 FROM information_schema.statistics
        WHERE table_schema=DATABASE() AND table_name='sf_supervision_agreement'
          AND non_unique=0
        GROUP BY index_name
        HAVING GROUP_CONCAT(column_name ORDER BY seq_in_index)
               = 'factory_job_no_capacity,del_flag'
    ) THEN
        INSERT INTO sf_supervision_agreement_normalization_collisions
        SELECT 'JOB_DEL_FLAG', sf_business_text_normalize_compact(factory_job_no_capacity),
               NULL, del_flag, COUNT(*), GROUP_CONCAT(agreement_id ORDER BY agreement_id)
        FROM sf_supervision_agreement
        GROUP BY sf_business_text_normalize_compact(factory_job_no_capacity), del_flag
        HAVING COUNT(*) > 1;
    ELSEIF EXISTS (
        SELECT 1 FROM information_schema.statistics
        WHERE table_schema=DATABASE() AND table_name='sf_supervision_agreement'
          AND non_unique=0
        GROUP BY index_name
        HAVING GROUP_CONCAT(column_name ORDER BY seq_in_index) = 'factory_job_no_capacity'
    ) THEN
        INSERT INTO sf_supervision_agreement_normalization_collisions
        SELECT 'JOB_ONLY', sf_business_text_normalize_compact(factory_job_no_capacity),
               NULL, NULL, COUNT(*), GROUP_CONCAT(agreement_id ORDER BY agreement_id)
        FROM sf_supervision_agreement
        GROUP BY sf_business_text_normalize_compact(factory_job_no_capacity)
        HAVING COUNT(*) > 1;
    ELSE
        INSERT INTO sf_supervision_agreement_normalization_collisions
        VALUES ('UNSUPPORTED_UNIQUE_INDEX', NULL, NULL, NULL, 1, NULL);
    END IF;
END$$
CALL sf_collect_agreement_normalization_collisions()$$
DROP PROCEDURE IF EXISTS sf_collect_agreement_normalization_collisions$$
DELIMITER ;

-- 固定输出摘要；空明细不再等同于“脚本没有执行”。仅厂内/供方计划允许保留原始业务键完全相同的确认重复。
SELECT scope_name, total_rows, matching_key_changes, existing_duplicate_groups,
       blocking_collision_groups,
       IF(blocking_collision_groups = 0, 'PASS', 'BLOCK') migration_status
FROM (
    SELECT '监造协议' scope_name,
           (SELECT COUNT(*) FROM sf_supervision_agreement) total_rows,
           (SELECT COUNT(*) FROM sf_supervision_agreement
             WHERE NOT (BINARY factory_job_no_capacity <=> BINARY sf_business_text_normalize_compact(factory_job_no_capacity))
                OR NOT (BINARY product_type <=> BINARY sf_business_text_normalize_compact(product_type))) matching_key_changes,
           0 existing_duplicate_groups,
           (SELECT COUNT(*) FROM sf_supervision_agreement_normalization_collisions) blocking_collision_groups
    UNION ALL
    SELECT '部套件计划',
           (SELECT COUNT(*) FROM sf_component_plan_detail),
           (SELECT COUNT(*) FROM sf_component_plan_detail
             WHERE NOT (BINARY job_no <=> BINARY sf_business_text_normalize_compact(job_no))
                OR NOT (BINARY ref_drawing_no <=> BINARY sf_business_text_normalize_compact(ref_drawing_no))
                OR NOT (BINARY component_name <=> BINARY sf_business_text_normalize_compact(component_name))
                OR NOT (BINARY process_name <=> BINARY sf_business_text_normalize_compact(process_name))),
           0,
           (SELECT COUNT(*) FROM (
                SELECT 1 FROM sf_component_plan_detail
                GROUP BY plan_id, sf_business_text_normalize_compact(job_no),
                         sf_business_text_normalize_compact(ref_drawing_no),
                         sf_business_text_normalize_compact(component_name),
                         sf_business_text_normalize_compact(process_name), start_date, del_flag
                HAVING COUNT(*) > 1
           ) collisions)
    UNION ALL
    SELECT '见证点模板',
           (SELECT COUNT(*) FROM sf_witness_point_template),
           (SELECT COUNT(*) FROM sf_witness_point_template
             WHERE NOT (BINARY product_type <=> BINARY sf_business_text_normalize_compact(product_type))
                OR NOT (BINARY component_name <=> BINARY sf_business_text_normalize_compact(component_name))),
           0,
           (SELECT COUNT(*) FROM (
                SELECT 1 FROM sf_witness_point_template
                GROUP BY sf_business_text_normalize_compact(product_type), is_nuclear, work_area_value,
                         sf_business_text_normalize_compact(component_name), witness_point_value,
                         plan_process_value, del_flag
                HAVING COUNT(*) > 1
           ) collisions)
    UNION ALL
    SELECT '厂内见证计划',
           (SELECT COUNT(*) FROM sf_internal_witness_plan WHERE del_flag='0'),
           (SELECT COUNT(*) FROM sf_internal_witness_plan WHERE del_flag='0' AND (
                    NOT (BINARY job_no <=> BINARY sf_business_text_normalize_compact(job_no))
                 OR NOT (BINARY plan_process_value <=> BINARY sf_business_text_normalize_compact(plan_process_value))
                 OR NOT (BINARY component_name <=> BINARY sf_business_text_normalize_compact(component_name))
                 OR NOT (BINARY witness_point_value <=> BINARY sf_business_text_normalize_compact(witness_point_value)))),
           (SELECT COUNT(*) FROM (
                SELECT 1 FROM sf_internal_witness_plan WHERE del_flag='0'
                GROUP BY sf_business_text_normalize_compact(job_no),
                         sf_business_text_normalize_compact(plan_process_value),
                         sf_business_text_normalize_compact(component_name),
                         sf_business_text_normalize_compact(witness_point_value)
                HAVING COUNT(*) > 1 AND COUNT(DISTINCT CONCAT_WS('|',
                    COALESCE(HEX(job_no), '<NULL>'), COALESCE(HEX(plan_process_value), '<NULL>'),
                    COALESCE(HEX(component_name), '<NULL>'), COALESCE(HEX(witness_point_value), '<NULL>'))) = 1
           ) duplicates),
           (SELECT COUNT(*) FROM (
                SELECT 1 FROM sf_internal_witness_plan WHERE del_flag='0'
                GROUP BY sf_business_text_normalize_compact(job_no),
                         sf_business_text_normalize_compact(plan_process_value),
                         sf_business_text_normalize_compact(component_name),
                         sf_business_text_normalize_compact(witness_point_value)
                HAVING COUNT(DISTINCT CONCAT_WS('|',
                    COALESCE(HEX(job_no), '<NULL>'), COALESCE(HEX(plan_process_value), '<NULL>'),
                    COALESCE(HEX(component_name), '<NULL>'), COALESCE(HEX(witness_point_value), '<NULL>'))) > 1
           ) collisions)
    UNION ALL
    SELECT '供方见证计划',
           (SELECT COUNT(*) FROM sf_supplier_witness_plan WHERE del_flag='0'),
           (SELECT COUNT(*) FROM sf_supplier_witness_plan WHERE del_flag='0' AND (
                    NOT (BINARY job_no <=> BINARY sf_business_text_normalize_compact(job_no))
                 OR NOT (BINARY plan_process <=> BINARY sf_business_text_normalize_compact(plan_process))
                 OR NOT (BINARY component_name <=> BINARY sf_business_text_normalize_compact(component_name))
                 OR NOT (BINARY witness_point <=> BINARY sf_business_text_normalize_compact(witness_point)))),
           (SELECT COUNT(*) FROM (
                SELECT 1 FROM sf_supplier_witness_plan WHERE del_flag='0'
                GROUP BY sf_business_text_normalize_compact(job_no), sf_business_text_normalize_compact(plan_process),
                         sf_business_text_normalize_compact(component_name), sf_business_text_normalize_compact(witness_point)
                HAVING COUNT(*) > 1 AND COUNT(DISTINCT CONCAT_WS('|',
                    COALESCE(HEX(job_no), '<NULL>'), COALESCE(HEX(plan_process), '<NULL>'),
                    COALESCE(HEX(component_name), '<NULL>'), COALESCE(HEX(witness_point), '<NULL>'))) = 1
           ) duplicates),
           (SELECT COUNT(*) FROM (
                SELECT 1 FROM sf_supplier_witness_plan WHERE del_flag='0'
                GROUP BY sf_business_text_normalize_compact(job_no), sf_business_text_normalize_compact(plan_process),
                         sf_business_text_normalize_compact(component_name), sf_business_text_normalize_compact(witness_point)
                HAVING COUNT(DISTINCT CONCAT_WS('|',
                    COALESCE(HEX(job_no), '<NULL>'), COALESCE(HEX(plan_process), '<NULL>'),
                    COALESCE(HEX(component_name), '<NULL>'), COALESCE(HEX(witness_point), '<NULL>'))) > 1
           ) collisions)
) summary;

-- BLOCK 明细：以下任一结果集非空时禁止执行升级。监造协议按数据库实际唯一索引口径检查。
SELECT 'BLOCK' result_type, '监造协议' scope, unique_layout,
       normalized_job_no, normalized_project_name, del_flag, collision_count, ids
FROM sf_supervision_agreement_normalization_collisions;

SELECT 'BLOCK' result_type, '部套件计划' scope, plan_id,
       sf_business_text_normalize_compact(job_no) job_no,
       sf_business_text_normalize_compact(ref_drawing_no) ref_drawing_no,
       sf_business_text_normalize_compact(component_name) component_name,
       sf_business_text_normalize_compact(process_name) process_name,
       start_date, del_flag, COUNT(*) collision_count, GROUP_CONCAT(detail_id ORDER BY detail_id) ids
FROM sf_component_plan_detail
GROUP BY plan_id, sf_business_text_normalize_compact(job_no),
         sf_business_text_normalize_compact(ref_drawing_no),
         sf_business_text_normalize_compact(component_name),
         sf_business_text_normalize_compact(process_name), start_date, del_flag HAVING COUNT(*) > 1;

SELECT 'BLOCK' result_type, '见证点模板' scope,
       sf_business_text_normalize_compact(product_type) product_type, is_nuclear, work_area_value,
       sf_business_text_normalize_compact(component_name) component_name,
       witness_point_value, plan_process_value, del_flag,
       COUNT(*) collision_count, GROUP_CONCAT(template_id ORDER BY template_id) ids
FROM sf_witness_point_template
GROUP BY sf_business_text_normalize_compact(product_type), is_nuclear, work_area_value,
         sf_business_text_normalize_compact(component_name), witness_point_value,
         plan_process_value, del_flag HAVING COUNT(*) > 1;

SELECT 'BLOCK' result_type, '厂内见证计划' scope,
       sf_business_text_normalize_compact(job_no) job_no,
       sf_business_text_normalize_compact(plan_process_value) plan_process_value,
       sf_business_text_normalize_compact(component_name) component_name,
       sf_business_text_normalize_compact(witness_point_value) witness_point_value,
       COUNT(*) collision_count, GROUP_CONCAT(plan_id ORDER BY plan_id) ids
FROM sf_internal_witness_plan WHERE del_flag='0'
GROUP BY sf_business_text_normalize_compact(job_no),
         sf_business_text_normalize_compact(plan_process_value),
         sf_business_text_normalize_compact(component_name),
         sf_business_text_normalize_compact(witness_point_value)
HAVING COUNT(DISTINCT CONCAT_WS('|',
           COALESCE(HEX(job_no), '<NULL>'), COALESCE(HEX(plan_process_value), '<NULL>'),
           COALESCE(HEX(component_name), '<NULL>'), COALESCE(HEX(witness_point_value), '<NULL>'))) > 1;

SELECT 'BLOCK' result_type, '供方见证计划' scope,
       sf_business_text_normalize_compact(job_no) job_no,
       sf_business_text_normalize_compact(plan_process) plan_process,
       sf_business_text_normalize_compact(component_name) component_name,
       sf_business_text_normalize_compact(witness_point) witness_point,
       COUNT(*) collision_count, GROUP_CONCAT(plan_id ORDER BY plan_id) ids
FROM sf_supplier_witness_plan WHERE del_flag='0'
GROUP BY sf_business_text_normalize_compact(job_no), sf_business_text_normalize_compact(plan_process),
         sf_business_text_normalize_compact(component_name), sf_business_text_normalize_compact(witness_point)
HAVING COUNT(DISTINCT CONCAT_WS('|',
           COALESCE(HEX(job_no), '<NULL>'), COALESCE(HEX(plan_process), '<NULL>'),
           COALESCE(HEX(component_name), '<NULL>'), COALESCE(HEX(witness_point), '<NULL>'))) > 1;

-- INFO 明细：原始业务键完全相同的确认重复保留，不阻断升级。
SELECT 'INFO_EXISTING_DUPLICATE' result_type, '厂内见证计划' scope,
       sf_business_text_normalize_compact(job_no) job_no,
       sf_business_text_normalize_compact(plan_process_value) plan_process_value,
       sf_business_text_normalize_compact(component_name) component_name,
       sf_business_text_normalize_compact(witness_point_value) witness_point_value,
       COUNT(*) duplicate_count, GROUP_CONCAT(plan_id ORDER BY plan_id) ids
FROM sf_internal_witness_plan WHERE del_flag='0'
GROUP BY sf_business_text_normalize_compact(job_no),
         sf_business_text_normalize_compact(plan_process_value),
         sf_business_text_normalize_compact(component_name),
         sf_business_text_normalize_compact(witness_point_value)
HAVING COUNT(*) > 1 AND COUNT(DISTINCT CONCAT_WS('|',
           COALESCE(HEX(job_no), '<NULL>'), COALESCE(HEX(plan_process_value), '<NULL>'),
           COALESCE(HEX(component_name), '<NULL>'), COALESCE(HEX(witness_point_value), '<NULL>'))) = 1;

SELECT 'INFO_EXISTING_DUPLICATE' result_type, '供方见证计划' scope,
       sf_business_text_normalize_compact(job_no) job_no,
       sf_business_text_normalize_compact(plan_process) plan_process,
       sf_business_text_normalize_compact(component_name) component_name,
       sf_business_text_normalize_compact(witness_point) witness_point,
       COUNT(*) duplicate_count, GROUP_CONCAT(plan_id ORDER BY plan_id) ids
FROM sf_supplier_witness_plan WHERE del_flag='0'
GROUP BY sf_business_text_normalize_compact(job_no), sf_business_text_normalize_compact(plan_process),
         sf_business_text_normalize_compact(component_name), sf_business_text_normalize_compact(witness_point)
HAVING COUNT(*) > 1 AND COUNT(DISTINCT CONCAT_WS('|',
           COALESCE(HEX(job_no), '<NULL>'), COALESCE(HEX(plan_process), '<NULL>'),
           COALESCE(HEX(component_name), '<NULL>'), COALESCE(HEX(witness_point), '<NULL>'))) = 1;
