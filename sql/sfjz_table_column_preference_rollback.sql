-- 表格默认设置与用户列偏好：工单 01 回滚脚本
-- 保护：任一新表存在数据时中止，避免静默丢失用户配置。

DROP PROCEDURE IF EXISTS rollback_sfjz_table_column_preference;
DELIMITER $$
CREATE PROCEDURE rollback_sfjz_table_column_preference()
BEGIN
    DECLARE configured_rows BIGINT DEFAULT 0;

    IF EXISTS (
        SELECT 1 FROM information_schema.tables
        WHERE table_schema = DATABASE() AND table_name = 'sys_table_column_default'
    ) THEN
        SELECT COUNT(*) INTO configured_rows FROM sys_table_column_default;
        IF configured_rows > 0 THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = 'sys_table_column_default 已存在配置数据，回滚已中止';
        END IF;
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.tables
        WHERE table_schema = DATABASE() AND table_name = 'sys_user_table_column_preference'
    ) THEN
        SELECT COUNT(*) INTO configured_rows FROM sys_user_table_column_preference;
        IF configured_rows > 0 THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = 'sys_user_table_column_preference 已存在用户偏好，回滚已中止';
        END IF;
    END IF;

    DROP TABLE IF EXISTS sys_user_table_column_preference;
    DROP TABLE IF EXISTS sys_table_column_default;
END$$
DELIMITER ;

CALL rollback_sfjz_table_column_preference();
DROP PROCEDURE IF EXISTS rollback_sfjz_table_column_preference;
