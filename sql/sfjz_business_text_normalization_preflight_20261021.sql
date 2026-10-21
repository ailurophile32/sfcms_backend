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

SELECT '监造协议' scope, sf_business_text_normalize_compact(factory_job_no_capacity) normalized_key,
       del_flag, COUNT(*) collision_count, GROUP_CONCAT(agreement_id ORDER BY agreement_id) ids
FROM sf_supervision_agreement
GROUP BY sf_business_text_normalize_compact(factory_job_no_capacity), del_flag HAVING COUNT(*) > 1;

SELECT '部套件计划' scope, plan_id,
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

SELECT '见证点模板' scope,
       sf_business_text_normalize_compact(product_type) product_type, is_nuclear, work_area_value,
       sf_business_text_normalize_compact(component_name) component_name,
       witness_point_value, plan_process_value, del_flag,
       COUNT(*) collision_count, GROUP_CONCAT(template_id ORDER BY template_id) ids
FROM sf_witness_point_template
GROUP BY sf_business_text_normalize_compact(product_type), is_nuclear, work_area_value,
         sf_business_text_normalize_compact(component_name), witness_point_value,
         plan_process_value, del_flag HAVING COUNT(*) > 1;

SELECT '厂内见证计划' scope,
       sf_business_text_normalize_compact(job_no) job_no,
       sf_business_text_normalize_compact(plan_process_value) plan_process_value,
       sf_business_text_normalize_compact(component_name) component_name,
       sf_business_text_normalize_compact(witness_point_value) witness_point_value,
       COUNT(*) collision_count, GROUP_CONCAT(plan_id ORDER BY plan_id) ids
FROM sf_internal_witness_plan WHERE del_flag='0'
GROUP BY sf_business_text_normalize_compact(job_no),
         sf_business_text_normalize_compact(plan_process_value),
         sf_business_text_normalize_compact(component_name),
         sf_business_text_normalize_compact(witness_point_value) HAVING COUNT(*) > 1;

SELECT '供方见证计划' scope,
       sf_business_text_normalize_compact(job_no) job_no,
       sf_business_text_normalize_compact(plan_process) plan_process,
       sf_business_text_normalize_compact(component_name) component_name,
       sf_business_text_normalize_compact(witness_point) witness_point,
       COUNT(*) collision_count, GROUP_CONCAT(plan_id ORDER BY plan_id) ids
FROM sf_supplier_witness_plan WHERE del_flag='0'
GROUP BY sf_business_text_normalize_compact(job_no), sf_business_text_normalize_compact(plan_process),
         sf_business_text_normalize_compact(component_name),
         sf_business_text_normalize_compact(witness_point) HAVING COUNT(*) > 1;
