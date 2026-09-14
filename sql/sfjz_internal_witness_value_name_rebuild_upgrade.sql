-- 厂内见证计划 / 见证点模板 value/name 字段彻底改造升级脚本
-- 适用版本：
-- 1. 工区、工序、见证点统一使用 *_value 保存字典值，*_name 保存显示名称快照。
-- 2. 旧字段 work_area / plan_process / witness_point 不再兼容，回填完成后删除。
-- 3. 核电质量计划控制点串使用 sf_internal_witness_plan.witness_point_type 保存。
-- 4. 见证点模板匹配口径改为 product_type + work_area_value + component_name + plan_process_value。
--
-- 执行前请先备份：
--   sf_internal_witness_plan
--   sf_witness_point_template
--   sys_table_column_default
--   sys_user_table_column_preference
--   sys_table_form_field_default
--
-- 注意：
--   如果旧字段里存在未维护到字典的工区、工序、见证点，本脚本不会中止。
--   能命中字典时写入 dict_value/dict_label；不能命中字典时，先把旧字段原文同时写入 *_value 和 *_name，
--   后续可继续人工补齐 sf_dict_type/sf_dict_data。

SET NAMES utf8mb4;

DELIMITER $$

DROP PROCEDURE IF EXISTS sp_sfjz_add_column_if_missing $$
CREATE PROCEDURE sp_sfjz_add_column_if_missing(
    IN p_table_name varchar(64),
    IN p_column_name varchar(64),
    IN p_definition text
)
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND table_name = p_table_name
          AND column_name = p_column_name
    ) THEN
        SET @sfjz_sql := CONCAT('ALTER TABLE `', p_table_name, '` ADD COLUMN `', p_column_name, '` ', p_definition);
        PREPARE sfjz_stmt FROM @sfjz_sql;
        EXECUTE sfjz_stmt;
        DEALLOCATE PREPARE sfjz_stmt;
    END IF;
END $$

DROP PROCEDURE IF EXISTS sp_sfjz_drop_column_if_exists $$
CREATE PROCEDURE sp_sfjz_drop_column_if_exists(
    IN p_table_name varchar(64),
    IN p_column_name varchar(64)
)
BEGIN
    IF EXISTS (
        SELECT 1
        FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND table_name = p_table_name
          AND column_name = p_column_name
    ) THEN
        SET @sfjz_sql := CONCAT('ALTER TABLE `', p_table_name, '` DROP COLUMN `', p_column_name, '`');
        PREPARE sfjz_stmt FROM @sfjz_sql;
        EXECUTE sfjz_stmt;
        DEALLOCATE PREPARE sfjz_stmt;
    END IF;
END $$

DROP PROCEDURE IF EXISTS sp_sfjz_drop_index_if_exists $$
CREATE PROCEDURE sp_sfjz_drop_index_if_exists(
    IN p_table_name varchar(64),
    IN p_index_name varchar(64)
)
BEGIN
    IF EXISTS (
        SELECT 1
        FROM information_schema.statistics
        WHERE table_schema = DATABASE()
          AND table_name = p_table_name
          AND index_name = p_index_name
    ) THEN
        SET @sfjz_sql := CONCAT('ALTER TABLE `', p_table_name, '` DROP INDEX `', p_index_name, '`');
        PREPARE sfjz_stmt FROM @sfjz_sql;
        EXECUTE sfjz_stmt;
        DEALLOCATE PREPARE sfjz_stmt;
    END IF;
END $$

DROP PROCEDURE IF EXISTS sp_sfjz_add_index_if_missing $$
CREATE PROCEDURE sp_sfjz_add_index_if_missing(
    IN p_table_name varchar(64),
    IN p_index_name varchar(64),
    IN p_definition text
)
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM information_schema.statistics
        WHERE table_schema = DATABASE()
          AND table_name = p_table_name
          AND index_name = p_index_name
    ) THEN
        SET @sfjz_sql := CONCAT('ALTER TABLE `', p_table_name, '` ADD ', p_definition);
        PREPARE sfjz_stmt FROM @sfjz_sql;
        EXECUTE sfjz_stmt;
        DEALLOCATE PREPARE sfjz_stmt;
    END IF;
END $$

DROP PROCEDURE IF EXISTS sp_sfjz_backfill_dict_snapshot $$
CREATE PROCEDURE sp_sfjz_backfill_dict_snapshot(
    IN p_table_name varchar(64),
    IN p_old_column_name varchar(64),
    IN p_value_column_name varchar(64),
    IN p_name_column_name varchar(64),
    IN p_dict_type varchar(100)
)
BEGIN
    IF EXISTS (
        SELECT 1
        FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND table_name = p_table_name
          AND column_name = p_old_column_name
    ) THEN
        SET @sfjz_sql := CONCAT(
            'UPDATE `', p_table_name, '` s ',
            'LEFT JOIN sf_dict_type dt ON dt.dict_type = ', QUOTE(p_dict_type),
            ' AND dt.status = ''0'' AND COALESCE(dt.del_flag, ''0'') = ''0'' ',
            'LEFT JOIN sf_dict_data dd ON dd.dict_id = dt.dict_id ',
            ' AND dd.status = ''0'' AND COALESCE(dd.del_flag, ''0'') = ''0'' ',
            ' AND (dd.dict_value = s.`', p_old_column_name, '` OR dd.dict_label = s.`', p_old_column_name, '`) ',
            'SET s.`', p_value_column_name, '` = CASE ',
            ' WHEN NULLIF(s.`', p_value_column_name, '`, '''') IS NOT NULL THEN s.`', p_value_column_name, '` ',
            ' ELSE COALESCE(dd.dict_value, s.`', p_old_column_name, '`, '''') END, ',
            's.`', p_name_column_name, '` = CASE ',
            ' WHEN NULLIF(s.`', p_name_column_name, '`, '''') IS NOT NULL THEN s.`', p_name_column_name, '` ',
            ' ELSE COALESCE(dd.dict_label, s.`', p_old_column_name, '`, '''') END ',
            'WHERE NULLIF(s.`', p_old_column_name, '`, '''') IS NOT NULL'
        );
        PREPARE sfjz_stmt FROM @sfjz_sql;
        EXECUTE sfjz_stmt;
        DEALLOCATE PREPARE sfjz_stmt;
    END IF;
END $$

DROP PROCEDURE IF EXISTS sp_sfjz_guard_template_duplicate $$
CREATE PROCEDURE sp_sfjz_guard_template_duplicate()
BEGIN
    DECLARE v_duplicate_count int DEFAULT 0;

    SELECT COUNT(1)
    INTO v_duplicate_count
    FROM (
        SELECT product_type, work_area_value, component_name, plan_process_value, del_flag
        FROM sf_witness_point_template
        WHERE COALESCE(del_flag, '0') = '0'
        GROUP BY product_type, work_area_value, component_name, plan_process_value, del_flag
        HAVING COUNT(1) > 1
    ) duplicate_rows;

    IF v_duplicate_count > 0 THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = '标准字段迁移中止：见证点模板新唯一口径存在重复数据';
    END IF;
END $$

DROP PROCEDURE IF EXISTS sp_sfjz_rename_table_column_key $$
CREATE PROCEDURE sp_sfjz_rename_table_column_key(
    IN p_config_table varchar(64),
    IN p_table_name varchar(128),
    IN p_old_column_key varchar(128),
    IN p_new_column_key varchar(128)
)
BEGIN
    DECLARE v_has_table int DEFAULT 0;
    DECLARE v_has_user_id int DEFAULT 0;
    DECLARE v_join_condition text;

    SELECT COUNT(1)
    INTO v_has_table
    FROM information_schema.tables
    WHERE table_schema = DATABASE()
      AND table_name = p_config_table
      AND table_type = 'BASE TABLE';

    IF v_has_table = 1 THEN
        SELECT COUNT(1)
        INTO v_has_user_id
        FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND table_name = p_config_table
          AND column_name = 'user_id';

        SET v_join_condition = IF(
            v_has_user_id = 1,
            'e.user_id = c.user_id AND e.table_name = c.table_name AND e.column_key = ',
            'e.table_name = c.table_name AND e.column_key = '
        );

        SET @sfjz_sql := CONCAT(
            'UPDATE `', p_config_table, '` c ',
            'LEFT JOIN `', p_config_table, '` e ON ', v_join_condition, QUOTE(p_new_column_key), ' ',
            'SET c.column_key = ', QUOTE(p_new_column_key), ', ',
            'c.update_by = ''admin'', c.update_time = SYSDATE() ',
            'WHERE c.table_name = ', QUOTE(p_table_name),
            ' AND c.column_key = ', QUOTE(p_old_column_key),
            ' AND e.id IS NULL'
        );
        PREPARE sfjz_stmt FROM @sfjz_sql;
        EXECUTE sfjz_stmt;
        DEALLOCATE PREPARE sfjz_stmt;

        SET @sfjz_sql := CONCAT(
            'DELETE c FROM `', p_config_table, '` c ',
            'JOIN `', p_config_table, '` e ON ', v_join_condition, QUOTE(p_new_column_key), ' ',
            'WHERE c.table_name = ', QUOTE(p_table_name),
            ' AND c.column_key = ', QUOTE(p_old_column_key)
        );
        PREPARE sfjz_stmt FROM @sfjz_sql;
        EXECUTE sfjz_stmt;
        DEALLOCATE PREPARE sfjz_stmt;
    END IF;
END $$

DROP PROCEDURE IF EXISTS sp_sfjz_insert_default_column_if_missing $$
CREATE PROCEDURE sp_sfjz_insert_default_column_if_missing(
    IN p_table_name varchar(128),
    IN p_column_key varchar(128),
    IN p_column_width int,
    IN p_column_order int
)
BEGIN
    IF EXISTS (
        SELECT 1
        FROM information_schema.tables
        WHERE table_schema = DATABASE()
          AND table_name = 'sys_table_column_default'
          AND table_type = 'BASE TABLE'
    ) THEN
        INSERT INTO sys_table_column_default(
            table_name, column_key, column_width, column_visible, column_order,
            create_by, create_time, update_by, update_time
        )
        SELECT p_table_name, p_column_key, p_column_width, '1', p_column_order,
               'admin', SYSDATE(), 'admin', SYSDATE()
        WHERE NOT EXISTS (
            SELECT 1
            FROM sys_table_column_default
            WHERE table_name = p_table_name
              AND column_key = p_column_key
        );
    END IF;
END $$

DELIMITER ;

-- 1. 新增标准字段。
CALL sp_sfjz_add_column_if_missing('sf_internal_witness_plan', 'work_area_value',
    'varchar(100) NOT NULL DEFAULT '''' COMMENT ''工区字典值''');
CALL sp_sfjz_add_column_if_missing('sf_internal_witness_plan', 'work_area_name',
    'varchar(100) NOT NULL DEFAULT '''' COMMENT ''工区名称快照''');
CALL sp_sfjz_add_column_if_missing('sf_internal_witness_plan', 'plan_process_value',
    'varchar(100) NOT NULL DEFAULT '''' COMMENT ''作业计划工序字典值''');
CALL sp_sfjz_add_column_if_missing('sf_internal_witness_plan', 'plan_process_name',
    'varchar(255) NOT NULL DEFAULT '''' COMMENT ''作业计划工序名称快照''');
CALL sp_sfjz_add_column_if_missing('sf_internal_witness_plan', 'witness_point_value',
    'varchar(100) NOT NULL DEFAULT '''' COMMENT ''见证点字典值''');
CALL sp_sfjz_add_column_if_missing('sf_internal_witness_plan', 'witness_point_name',
    'varchar(255) NOT NULL DEFAULT '''' COMMENT ''见证点名称快照''');
CALL sp_sfjz_add_column_if_missing('sf_internal_witness_plan', 'witness_point_type',
    'varchar(10) NOT NULL DEFAULT '''' COMMENT ''核电来源控制点串；广核两位，中核三位，空列用-占位''');

CALL sp_sfjz_add_column_if_missing('sf_witness_point_template', 'work_area_value',
    'varchar(100) NOT NULL DEFAULT '''' COMMENT ''工区字典值''');
CALL sp_sfjz_add_column_if_missing('sf_witness_point_template', 'work_area_name',
    'varchar(100) NOT NULL DEFAULT '''' COMMENT ''工区名称快照''');
CALL sp_sfjz_add_column_if_missing('sf_witness_point_template', 'plan_process_value',
    'varchar(100) NOT NULL DEFAULT '''' COMMENT ''作业计划工序字典值''');
CALL sp_sfjz_add_column_if_missing('sf_witness_point_template', 'plan_process_name',
    'varchar(255) NOT NULL DEFAULT '''' COMMENT ''作业计划工序名称快照''');
CALL sp_sfjz_add_column_if_missing('sf_witness_point_template', 'witness_point_value',
    'varchar(100) NOT NULL DEFAULT '''' COMMENT ''见证点字典值''');
CALL sp_sfjz_add_column_if_missing('sf_witness_point_template', 'witness_point_name',
    'varchar(255) NOT NULL DEFAULT '''' COMMENT ''见证点名称快照''');

-- 2. 旧字段内容按字典回填到标准 value/name 字段。
-- 字典匹配顺序：dict_value 或 dict_label 命中均可，最终保存 dict_value + dict_label。
-- 未命中字典时不阻断迁移，先把旧字段原文同时保存到 value/name。
CALL sp_sfjz_backfill_dict_snapshot('sf_internal_witness_plan', 'work_area', 'work_area_value', 'work_area_name', 'work_area');
CALL sp_sfjz_backfill_dict_snapshot('sf_internal_witness_plan', 'plan_process', 'plan_process_value', 'plan_process_name', 'plan_process');
CALL sp_sfjz_backfill_dict_snapshot('sf_internal_witness_plan', 'witness_point', 'witness_point_value', 'witness_point_name', 'witness_point');

CALL sp_sfjz_backfill_dict_snapshot('sf_witness_point_template', 'work_area', 'work_area_value', 'work_area_name', 'work_area');
CALL sp_sfjz_backfill_dict_snapshot('sf_witness_point_template', 'plan_process', 'plan_process_value', 'plan_process_name', 'plan_process');
CALL sp_sfjz_backfill_dict_snapshot('sf_witness_point_template', 'witness_point', 'witness_point_value', 'witness_point_name', 'witness_point');

-- 3. 表格列配置从旧 column_key 改为新 column_key。
CALL sp_sfjz_rename_table_column_key('sys_table_column_default', 'plan-internal-witness-plan', 'workArea', 'workAreaValue');
CALL sp_sfjz_rename_table_column_key('sys_table_column_default', 'plan-internal-witness-plan', 'planProcess', 'planProcessValue');
CALL sp_sfjz_rename_table_column_key('sys_table_column_default', 'plan-internal-witness-plan', 'witnessPoint', 'witnessPointValue');
CALL sp_sfjz_insert_default_column_if_missing('plan-internal-witness-plan', 'witnessPointType', 100, 7);

CALL sp_sfjz_rename_table_column_key('sys_table_column_default', 'basic-witness-template', 'workArea', 'workAreaValue');
CALL sp_sfjz_rename_table_column_key('sys_table_column_default', 'basic-witness-template', 'planProcess', 'planProcessValue');
CALL sp_sfjz_rename_table_column_key('sys_table_column_default', 'basic-witness-template', 'witnessPoint', 'witnessPointValue');

CALL sp_sfjz_rename_table_column_key('sys_user_table_column_preference', 'plan-internal-witness-plan', 'workArea', 'workAreaValue');
CALL sp_sfjz_rename_table_column_key('sys_user_table_column_preference', 'plan-internal-witness-plan', 'planProcess', 'planProcessValue');
CALL sp_sfjz_rename_table_column_key('sys_user_table_column_preference', 'plan-internal-witness-plan', 'witnessPoint', 'witnessPointValue');

CALL sp_sfjz_rename_table_column_key('sys_user_table_column_preference', 'basic-witness-template', 'workArea', 'workAreaValue');
CALL sp_sfjz_rename_table_column_key('sys_user_table_column_preference', 'basic-witness-template', 'planProcess', 'planProcessValue');
CALL sp_sfjz_rename_table_column_key('sys_user_table_column_preference', 'basic-witness-template', 'witnessPoint', 'witnessPointValue');

CALL sp_sfjz_rename_table_column_key('sys_table_form_field_default', 'plan-internal-witness-plan', 'workArea', 'workAreaValue');
CALL sp_sfjz_rename_table_column_key('sys_table_form_field_default', 'plan-internal-witness-plan', 'planProcess', 'planProcessValue');
CALL sp_sfjz_rename_table_column_key('sys_table_form_field_default', 'plan-internal-witness-plan', 'witnessPoint', 'witnessPointValue');

CALL sp_sfjz_rename_table_column_key('sys_table_form_field_default', 'basic-witness-template', 'workArea', 'workAreaValue');
CALL sp_sfjz_rename_table_column_key('sys_table_form_field_default', 'basic-witness-template', 'planProcess', 'planProcessValue');
CALL sp_sfjz_rename_table_column_key('sys_table_form_field_default', 'basic-witness-template', 'witnessPoint', 'witnessPointValue');

-- 4. 重建索引到标准字段。
CALL sp_sfjz_drop_index_if_exists('sf_internal_witness_plan', 'idx_sf_iwp_template_relation');
CALL sp_sfjz_drop_index_if_exists('sf_internal_witness_plan', 'idx_sf_iwp_template_relation_value');
CALL sp_sfjz_add_index_if_missing('sf_internal_witness_plan', 'idx_sf_iwp_template_relation_value',
    'INDEX `idx_sf_iwp_template_relation_value` (`del_flag`, `work_area_value`, `component_name`, `plan_process_value`, `witness_point_value`)');

CALL sp_sfjz_drop_index_if_exists('sf_witness_point_template', 'uk_sf_wpt_match');
CALL sp_sfjz_drop_index_if_exists('sf_witness_point_template', 'idx_sf_wpt_query');
CALL sp_sfjz_drop_index_if_exists('sf_witness_point_template', 'idx_sf_witness_point_template_plan_process');
CALL sp_sfjz_drop_index_if_exists('sf_witness_point_template', 'idx_sf_wpt_relation');
CALL sp_sfjz_drop_index_if_exists('sf_witness_point_template', 'idx_sf_wpt_relation_value');
CALL sp_sfjz_drop_index_if_exists('sf_witness_point_template', 'idx_sf_wpt_selector');

CALL sp_sfjz_guard_template_duplicate();

CALL sp_sfjz_add_index_if_missing('sf_witness_point_template', 'uk_sf_wpt_match',
    'UNIQUE INDEX `uk_sf_wpt_match` (`product_type`, `work_area_value`, `component_name`, `plan_process_value`, `del_flag`)');
CALL sp_sfjz_add_index_if_missing('sf_witness_point_template', 'idx_sf_wpt_query',
    'INDEX `idx_sf_wpt_query` (`product_type`, `work_area_value`, `component_name`, `witness_point_value`, `is_nuclear`)');
CALL sp_sfjz_add_index_if_missing('sf_witness_point_template', 'idx_sf_witness_point_template_plan_process',
    'INDEX `idx_sf_witness_point_template_plan_process` (`plan_process_value`)');
CALL sp_sfjz_add_index_if_missing('sf_witness_point_template', 'idx_sf_wpt_relation_value',
    'INDEX `idx_sf_wpt_relation_value` (`work_area_value`, `component_name`, `plan_process_value`, `witness_point_value`)');
CALL sp_sfjz_add_index_if_missing('sf_witness_point_template', 'idx_sf_wpt_selector',
    'INDEX `idx_sf_wpt_selector` (`work_area_value`, `component_name`, `plan_process_value`, `template_id`)');

-- 5. 删除旧字段。至此运行时代码只读写标准字段。
CALL sp_sfjz_drop_column_if_exists('sf_internal_witness_plan', 'work_area');
CALL sp_sfjz_drop_column_if_exists('sf_internal_witness_plan', 'plan_process');
CALL sp_sfjz_drop_column_if_exists('sf_internal_witness_plan', 'witness_point');
CALL sp_sfjz_drop_column_if_exists('sf_witness_point_template', 'work_area');
CALL sp_sfjz_drop_column_if_exists('sf_witness_point_template', 'plan_process');
CALL sp_sfjz_drop_column_if_exists('sf_witness_point_template', 'witness_point');

-- 6. 输出检查结果。
SELECT 'sf_internal_witness_plan' AS table_name,
       COUNT(1) AS active_rows,
       SUM(CASE WHEN NULLIF(plan_process_value, '') IS NULL THEN 1 ELSE 0 END) AS empty_plan_process_value,
       SUM(CASE WHEN NULLIF(witness_point_value, '') IS NULL THEN 1 ELSE 0 END) AS empty_witness_point_value,
       SUM(CASE WHEN source_type = 0 AND NULLIF(witness_point_type, '') IS NULL THEN 1 ELSE 0 END) AS empty_nuclear_witness_point_type
FROM sf_internal_witness_plan
WHERE COALESCE(del_flag, '0') = '0';

SELECT 'sf_witness_point_template' AS table_name,
       COUNT(1) AS active_rows,
       SUM(CASE WHEN NULLIF(work_area_value, '') IS NULL THEN 1 ELSE 0 END) AS empty_work_area_value,
       SUM(CASE WHEN NULLIF(plan_process_value, '') IS NULL THEN 1 ELSE 0 END) AS empty_plan_process_value,
       SUM(CASE WHEN NULLIF(witness_point_value, '') IS NULL THEN 1 ELSE 0 END) AS empty_witness_point_value
FROM sf_witness_point_template
WHERE COALESCE(del_flag, '0') = '0';

SELECT table_name, index_name, non_unique,
       GROUP_CONCAT(column_name ORDER BY seq_in_index) AS index_columns
FROM information_schema.statistics
WHERE table_schema = DATABASE()
  AND table_name IN ('sf_internal_witness_plan', 'sf_witness_point_template')
  AND index_name IN (
      'idx_sf_iwp_template_relation_value',
      'uk_sf_wpt_match',
      'idx_sf_wpt_query',
      'idx_sf_witness_point_template_plan_process',
      'idx_sf_wpt_relation_value',
      'idx_sf_wpt_selector'
  )
GROUP BY table_name, index_name, non_unique
ORDER BY table_name, index_name;

DROP PROCEDURE IF EXISTS sp_sfjz_add_column_if_missing;
DROP PROCEDURE IF EXISTS sp_sfjz_drop_column_if_exists;
DROP PROCEDURE IF EXISTS sp_sfjz_drop_index_if_exists;
DROP PROCEDURE IF EXISTS sp_sfjz_add_index_if_missing;
DROP PROCEDURE IF EXISTS sp_sfjz_backfill_dict_snapshot;
DROP PROCEDURE IF EXISTS sp_sfjz_guard_template_duplicate;
DROP PROCEDURE IF EXISTS sp_sfjz_rename_table_column_key;
DROP PROCEDURE IF EXISTS sp_sfjz_insert_default_column_if_missing;
