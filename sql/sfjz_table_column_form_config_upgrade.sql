-- 自定义列与表单配置：C02 数据库升级脚本
-- 目标：扩展系统默认列覆盖，并新增生产调度表单字段默认稀疏覆盖表。
-- 约束：不初始化业务字段配置，不修改用户个人偏好表，不创建客户菜单或新权限。
-- 执行说明：MySQL DDL 会隐式提交；脚本支持根据已完成对象重复执行，但不承诺跨多个 DDL 的事务原子性。

SET NAMES utf8mb4;

DROP PROCEDURE IF EXISTS upgrade_sfjz_table_column_form_config;
DELIMITER $$
CREATE PROCEDURE upgrade_sfjz_table_column_form_config()
BEGIN
    DECLARE base_object_count INT DEFAULT 0;
    DECLARE base_table_count INT DEFAULT 0;
    DECLARE display_name_count INT DEFAULT 0;
    DECLARE user_customizable_count INT DEFAULT 0;
    DECLARE form_object_count INT DEFAULT 0;
    DECLARE form_table_count INT DEFAULT 0;
    DECLARE expected_column_count INT DEFAULT 0;
    DECLARE actual_column_count INT DEFAULT 0;
    DECLARE expected_index_count INT DEFAULT 0;
    DECLARE actual_index_count INT DEFAULT 0;
    DECLARE expected_table_count INT DEFAULT 0;

    SELECT COUNT(*) INTO base_object_count
    FROM information_schema.tables
    WHERE table_schema = DATABASE()
      AND table_name = 'sys_table_column_default';

    SELECT COUNT(*) INTO base_table_count
    FROM information_schema.tables
    WHERE table_schema = DATABASE()
      AND table_name = 'sys_table_column_default'
      AND table_type = 'BASE TABLE';

    IF base_object_count <> 1 OR base_table_count <> 1 THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = '缺少唯一的 sys_table_column_default 基线表，或同名对象不是基础表，升级已中止';
    END IF;

    SELECT COUNT(*) INTO expected_column_count
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND table_name = 'sys_table_column_default'
      AND column_name = 'column_order'
      AND column_type = 'int'
      AND is_nullable = 'YES'
      AND column_default IS NULL;
    IF expected_column_count <> 1 THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'sys_table_column_default.column_order 基线字段缺失或定义冲突，升级已中止';
    END IF;

    SELECT COUNT(*) INTO display_name_count
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND table_name = 'sys_table_column_default'
      AND column_name = 'display_name';
    IF display_name_count = 1 THEN
        SELECT COUNT(*) INTO expected_column_count
        FROM information_schema.columns display_column
        WHERE display_column.table_schema = DATABASE()
          AND display_column.table_name = 'sys_table_column_default'
          AND display_column.column_name = 'display_name'
          AND display_column.data_type = 'varchar'
          AND display_column.character_maximum_length = 128
          AND display_column.is_nullable = 'YES'
          AND display_column.column_default IS NULL
          AND display_column.column_comment = 'C02:系统显示名称，NULL表示不覆盖代码名称'
          AND display_column.ordinal_position = (
              SELECT base_column.ordinal_position + 1
              FROM information_schema.columns base_column
              WHERE base_column.table_schema = DATABASE()
                AND base_column.table_name = 'sys_table_column_default'
                AND base_column.column_name = 'column_order'
          );
        IF expected_column_count <> 1 THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = 'sys_table_column_default.display_name 定义或C02归属特征冲突，升级已中止';
        END IF;
    END IF;

    SELECT COUNT(*) INTO user_customizable_count
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND table_name = 'sys_table_column_default'
      AND column_name = 'user_customizable';
    IF user_customizable_count = 1 THEN
        IF display_name_count <> 1 THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = 'user_customizable 存在但 display_name 缺失，升级已中止';
        END IF;

        SELECT COUNT(*) INTO expected_column_count
        FROM information_schema.columns customizable_column
        WHERE customizable_column.table_schema = DATABASE()
          AND customizable_column.table_name = 'sys_table_column_default'
          AND customizable_column.column_name = 'user_customizable'
          AND customizable_column.data_type = 'char'
          AND customizable_column.character_maximum_length = 1
          AND customizable_column.is_nullable = 'YES'
          AND customizable_column.column_default IS NULL
          AND customizable_column.column_comment = 'C02:是否允许用户自定义：1允许、0禁止、NULL不覆盖代码默认'
          AND customizable_column.ordinal_position = (
              SELECT display_column.ordinal_position + 1
              FROM information_schema.columns display_column
              WHERE display_column.table_schema = DATABASE()
                AND display_column.table_name = 'sys_table_column_default'
                AND display_column.column_name = 'display_name'
          );
        IF expected_column_count <> 1 THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = 'sys_table_column_default.user_customizable 定义或C02归属特征冲突，升级已中止';
        END IF;
    END IF;

    SELECT COUNT(*) INTO form_object_count
    FROM information_schema.tables
    WHERE table_schema = DATABASE()
      AND table_name = 'sys_table_form_field_default';

    SELECT COUNT(*) INTO form_table_count
    FROM information_schema.tables
    WHERE table_schema = DATABASE()
      AND table_name = 'sys_table_form_field_default'
      AND table_type = 'BASE TABLE';

    IF form_object_count = 1 AND form_table_count <> 1 THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'sys_table_form_field_default 同名对象不是基础表，升级已中止';
    END IF;

    IF form_table_count = 1 THEN
        SELECT COUNT(*) INTO expected_table_count
        FROM information_schema.tables
        WHERE table_schema = DATABASE()
          AND table_name = 'sys_table_form_field_default'
          AND table_type = 'BASE TABLE'
          AND engine = 'InnoDB'
          AND table_collation LIKE 'utf8mb4%'
          AND table_comment = 'C02:表单字段系统默认稀疏覆盖';
        IF expected_table_count <> 1 THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = 'sys_table_form_field_default 表属性或C02归属特征冲突，升级已中止';
        END IF;

        SELECT COUNT(*) INTO actual_column_count
        FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND table_name = 'sys_table_form_field_default';

        SELECT COUNT(*) INTO expected_column_count
        FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND table_name = 'sys_table_form_field_default'
          AND (
              (ordinal_position = 1 AND column_name = 'id' AND column_type = 'bigint'
                  AND is_nullable = 'NO' AND column_default IS NULL
                  AND extra = 'auto_increment')
              OR (ordinal_position = 2 AND column_name = 'table_name' AND column_type = 'varchar(128)'
                  AND is_nullable = 'NO' AND column_default IS NULL)
              OR (ordinal_position = 3 AND column_name = 'column_key' AND column_type = 'varchar(128)'
                  AND is_nullable = 'NO' AND column_default IS NULL)
              OR (ordinal_position = 4 AND column_name = 'add_visible' AND column_type = 'char(1)'
                  AND is_nullable = 'YES' AND column_default IS NULL)
              OR (ordinal_position = 5 AND column_name = 'add_order' AND column_type = 'int'
                  AND is_nullable = 'YES' AND column_default IS NULL)
              OR (ordinal_position = 6 AND column_name = 'add_required' AND column_type = 'char(1)'
                  AND is_nullable = 'YES' AND column_default IS NULL)
              OR (ordinal_position = 7 AND column_name = 'add_region_key' AND column_type = 'varchar(64)'
                  AND is_nullable = 'YES' AND column_default IS NULL)
              OR (ordinal_position = 8 AND column_name = 'add_component' AND column_type = 'varchar(64)'
                  AND is_nullable = 'YES' AND column_default IS NULL)
              OR (ordinal_position = 9 AND column_name = 'add_props_json' AND data_type = 'json'
                  AND is_nullable = 'YES' AND column_default IS NULL)
              OR (ordinal_position = 10 AND column_name = 'edit_visible' AND column_type = 'char(1)'
                  AND is_nullable = 'YES' AND column_default IS NULL)
              OR (ordinal_position = 11 AND column_name = 'edit_order' AND column_type = 'int'
                  AND is_nullable = 'YES' AND column_default IS NULL)
              OR (ordinal_position = 12 AND column_name = 'edit_required' AND column_type = 'char(1)'
                  AND is_nullable = 'YES' AND column_default IS NULL)
              OR (ordinal_position = 13 AND column_name = 'edit_region_key' AND column_type = 'varchar(64)'
                  AND is_nullable = 'YES' AND column_default IS NULL)
              OR (ordinal_position = 14 AND column_name = 'edit_component' AND column_type = 'varchar(64)'
                  AND is_nullable = 'YES' AND column_default IS NULL)
              OR (ordinal_position = 15 AND column_name = 'edit_props_json' AND data_type = 'json'
                  AND is_nullable = 'YES' AND column_default IS NULL)
              OR (ordinal_position = 16 AND column_name = 'create_by' AND column_type = 'varchar(64)'
                  AND is_nullable = 'YES' AND column_default = '')
              OR (ordinal_position = 17 AND column_name = 'create_time' AND data_type = 'datetime'
                  AND is_nullable = 'YES' AND column_default IS NULL)
              OR (ordinal_position = 18 AND column_name = 'update_by' AND column_type = 'varchar(64)'
                  AND is_nullable = 'YES' AND column_default = '')
              OR (ordinal_position = 19 AND column_name = 'update_time' AND data_type = 'datetime'
                  AND is_nullable = 'YES' AND column_default IS NULL)
          );
        IF actual_column_count <> 19 OR expected_column_count <> 19 THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = 'sys_table_form_field_default 表结构冲突，升级已中止';
        END IF;

        SELECT COUNT(*) INTO actual_index_count
        FROM information_schema.statistics
        WHERE table_schema = DATABASE()
          AND table_name = 'sys_table_form_field_default';
        IF actual_index_count <> 3 THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = 'sys_table_form_field_default 索引数量冲突，升级已中止';
        END IF;

        SELECT COUNT(*) INTO expected_index_count
        FROM information_schema.statistics
        WHERE table_schema = DATABASE()
          AND table_name = 'sys_table_form_field_default'
          AND index_name = 'PRIMARY'
          AND non_unique = 0
          AND seq_in_index = 1
          AND column_name = 'id'
          AND sub_part IS NULL;
        IF expected_index_count <> 1 THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = 'sys_table_form_field_default 主键定义冲突，升级已中止';
        END IF;

        SELECT COUNT(*) INTO expected_index_count
        FROM information_schema.statistics
        WHERE table_schema = DATABASE()
          AND table_name = 'sys_table_form_field_default'
          AND index_name = 'uk_table_form_field_default'
          AND non_unique = 0
          AND sub_part IS NULL
          AND ((seq_in_index = 1 AND column_name = 'table_name')
            OR (seq_in_index = 2 AND column_name = 'column_key'));
        IF expected_index_count <> 2 THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = 'sys_table_form_field_default 唯一索引定义冲突，升级已中止';
        END IF;
    END IF;

    IF display_name_count = 0 AND user_customizable_count = 0 THEN
        ALTER TABLE sys_table_column_default
            ADD COLUMN display_name VARCHAR(128) NULL
                COMMENT 'C02:系统显示名称，NULL表示不覆盖代码名称'
                AFTER column_order,
            ADD COLUMN user_customizable CHAR(1) NULL
                COMMENT 'C02:是否允许用户自定义：1允许、0禁止、NULL不覆盖代码默认'
                AFTER display_name;
    ELSEIF display_name_count = 1 AND user_customizable_count = 0 THEN
        ALTER TABLE sys_table_column_default
            ADD COLUMN user_customizable CHAR(1) NULL
                COMMENT 'C02:是否允许用户自定义：1允许、0禁止、NULL不覆盖代码默认'
                AFTER display_name;
    END IF;

    IF form_table_count = 0 THEN
        CREATE TABLE sys_table_form_field_default (
            id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
            table_name VARCHAR(128) NOT NULL COMMENT '代码注册中心中的稳定表格标识',
            column_key VARCHAR(128) NOT NULL COMMENT '代码注册中心中的稳定字段标识',
            add_visible CHAR(1) NULL COMMENT '新增阶段显隐：1显示、0隐藏、NULL不覆盖',
            add_order INT NULL COMMENT '新增阶段顺序，NULL不覆盖代码默认',
            add_required CHAR(1) NULL COMMENT '新增阶段附加必填：1必填、0不附加、NULL不覆盖',
            add_region_key VARCHAR(64) NULL COMMENT '新增阶段代码注册区域标识',
            add_component VARCHAR(64) NULL COMMENT '新增阶段代码允许控件标识',
            add_props_json JSON NULL COMMENT '新增阶段白名单附加属性JSON',
            edit_visible CHAR(1) NULL COMMENT '编辑阶段显隐：1显示、0隐藏、NULL不覆盖',
            edit_order INT NULL COMMENT '编辑阶段顺序，NULL不覆盖代码默认',
            edit_required CHAR(1) NULL COMMENT '编辑阶段附加必填：1必填、0不附加、NULL不覆盖',
            edit_region_key VARCHAR(64) NULL COMMENT '编辑阶段代码注册区域标识',
            edit_component VARCHAR(64) NULL COMMENT '编辑阶段代码允许控件标识',
            edit_props_json JSON NULL COMMENT '编辑阶段白名单附加属性JSON',
            create_by VARCHAR(64) DEFAULT '' COMMENT '创建人',
            create_time DATETIME NULL COMMENT '创建时间',
            update_by VARCHAR(64) DEFAULT '' COMMENT '更新人',
            update_time DATETIME NULL COMMENT '更新时间',
            PRIMARY KEY (id),
            UNIQUE KEY uk_table_form_field_default (table_name, column_key)
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='C02:表单字段系统默认稀疏覆盖';
    END IF;
END$$
DELIMITER ;

CALL upgrade_sfjz_table_column_form_config();
DROP PROCEDURE IF EXISTS upgrade_sfjz_table_column_form_config;

SELECT column_name, column_type, is_nullable, column_comment
FROM information_schema.columns
WHERE table_schema = DATABASE()
  AND table_name = 'sys_table_column_default'
  AND column_name IN ('display_name', 'user_customizable')
ORDER BY ordinal_position;

SELECT table_name, index_name, non_unique,
       GROUP_CONCAT(column_name ORDER BY seq_in_index) AS index_columns
FROM information_schema.statistics
WHERE table_schema = DATABASE()
  AND table_name = 'sys_table_form_field_default'
GROUP BY table_name, index_name, non_unique
ORDER BY index_name;
