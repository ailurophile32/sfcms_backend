-- 自定义列与表单配置：C02 数据库回滚脚本
-- 保护：仅删除带C02归属特征且未写入配置的数据结构；不删除原系统默认和用户个人偏好数据。
-- 执行说明：MySQL DDL 会隐式提交；脚本支持根据剩余对象重复执行，但不承诺跨多个 DDL 的事务原子性。

SET NAMES utf8mb4;

DROP PROCEDURE IF EXISTS rollback_sfjz_table_column_form_config;
DELIMITER $$
CREATE PROCEDURE rollback_sfjz_table_column_form_config()
BEGIN
    DECLARE base_object_count INT DEFAULT 0;
    DECLARE base_table_count INT DEFAULT 0;
    DECLARE display_name_count INT DEFAULT 0;
    DECLARE user_customizable_count INT DEFAULT 0;
    DECLARE form_object_count INT DEFAULT 0;
    DECLARE form_table_count INT DEFAULT 0;
    DECLARE configured_rows BIGINT DEFAULT 0;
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
            SET MESSAGE_TEXT = '缺少唯一的 sys_table_column_default 基线表，或同名对象不是基础表，回滚已中止';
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
            SET MESSAGE_TEXT = 'sys_table_column_default.column_order 基线字段缺失或定义冲突，回滚已中止';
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
                SET MESSAGE_TEXT = 'sys_table_column_default.display_name 定义或C02归属特征冲突，回滚已中止';
        END IF;

        SELECT COUNT(*) INTO configured_rows
        FROM sys_table_column_default
        WHERE display_name IS NOT NULL;
        IF configured_rows > 0 THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = 'display_name 已存在系统显示名称配置，回滚已中止';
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
                SET MESSAGE_TEXT = 'user_customizable 存在但 display_name 缺失，回滚已中止';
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
                SET MESSAGE_TEXT = 'sys_table_column_default.user_customizable 定义或C02归属特征冲突，回滚已中止';
        END IF;

        SELECT COUNT(*) INTO configured_rows
        FROM sys_table_column_default
        WHERE user_customizable IS NOT NULL;
        IF configured_rows > 0 THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = 'user_customizable 已存在用户自定义限制，回滚已中止';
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
            SET MESSAGE_TEXT = 'sys_table_form_field_default 同名对象不是基础表，回滚已中止';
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
                SET MESSAGE_TEXT = 'sys_table_form_field_default 表属性或C02归属特征冲突，回滚已中止';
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
                SET MESSAGE_TEXT = 'sys_table_form_field_default 表结构冲突，回滚已中止';
        END IF;

        SELECT COUNT(*) INTO actual_index_count
        FROM information_schema.statistics
        WHERE table_schema = DATABASE()
          AND table_name = 'sys_table_form_field_default';
        IF actual_index_count <> 3 THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = 'sys_table_form_field_default 索引数量冲突，回滚已中止';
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
                SET MESSAGE_TEXT = 'sys_table_form_field_default 主键定义冲突，回滚已中止';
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
                SET MESSAGE_TEXT = 'sys_table_form_field_default 唯一索引定义冲突，回滚已中止';
        END IF;

        SELECT COUNT(*) INTO configured_rows
        FROM sys_table_form_field_default;
        IF configured_rows > 0 THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = 'sys_table_form_field_default 已存在表单配置，回滚已中止';
        END IF;
    END IF;

    IF form_table_count = 1 THEN
        DROP TABLE sys_table_form_field_default;
    END IF;

    IF user_customizable_count = 1 AND display_name_count = 1 THEN
        ALTER TABLE sys_table_column_default
            DROP COLUMN user_customizable,
            DROP COLUMN display_name;
    ELSEIF user_customizable_count = 1 THEN
        ALTER TABLE sys_table_column_default
            DROP COLUMN user_customizable;
    ELSEIF display_name_count = 1 THEN
        ALTER TABLE sys_table_column_default
            DROP COLUMN display_name;
    END IF;
END$$
DELIMITER ;

CALL rollback_sfjz_table_column_form_config();
DROP PROCEDURE IF EXISTS rollback_sfjz_table_column_form_config;
