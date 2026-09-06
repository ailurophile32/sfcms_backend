-- 菜单默认滚动升级：先执行个人滚动升级，再执行本脚本，最后部署新版后端和前端。
-- MySQL 8，同一连接完整执行；需要 CREATE ROUTINE、ALTER ROUTINE 和 ALTER 权限。
-- 复用 uk_table_column_default(table_name,column_key)，不新建表、不回填个人数据。
SET NAMES utf8mb4;
DROP PROCEDURE IF EXISTS upgrade_sfjz_table_scroll_default;
DELIMITER $$
CREATE PROCEDURE upgrade_sfjz_table_scroll_default()
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.tables
        WHERE table_schema = DATABASE() AND table_name = 'sys_table_column_default'
          AND table_type = 'BASE TABLE'
    ) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '升级中止：请先选择数据库并确认系统默认基线表存在';
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE() AND table_name = 'sys_table_column_default'
          AND column_name = 'scroll_mode'
    ) THEN
        IF NOT EXISTS (
            SELECT 1 FROM information_schema.columns
            WHERE table_schema = DATABASE() AND table_name = 'sys_table_column_default'
              AND column_name = 'scroll_mode' AND column_type IN ('tinyint', 'tinyint(4)')
              AND is_nullable = 'YES' AND column_default IS NULL AND extra = ''
              AND column_comment = '菜单默认滚动：0表格内滚动，1页面滚动；仅__table_preference__保留记录使用'
        ) THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '升级中止：已有 scroll_mode 定义不匹配，请人工核对';
        END IF;
    ELSE
        ALTER TABLE sys_table_column_default ADD COLUMN scroll_mode TINYINT NULL DEFAULT NULL
            COMMENT '菜单默认滚动：0表格内滚动，1页面滚动；仅__table_preference__保留记录使用';
    END IF;
END$$
DELIMITER ;
CALL upgrade_sfjz_table_scroll_default();
DROP PROCEDURE IF EXISTS upgrade_sfjz_table_scroll_default;

SHOW COLUMNS FROM sys_table_column_default LIKE 'scroll_mode';
