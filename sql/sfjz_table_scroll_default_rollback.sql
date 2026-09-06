-- 仅撤销菜单默认滚动扩展；个人滚动字段及全部个人偏好保留。
-- 先停止新版写入并备份 sys_table_column_default，执行后部署不读取系统默认 scroll_mode 的旧版本。
-- 物理清理的仅为默认表格级保留记录；已发布的模式只能通过备份恢复，真实业务列配置不受影响。
-- MySQL 8，同一连接完整执行；需要 CREATE ROUTINE、ALTER ROUTINE、DELETE 和 ALTER 权限。
-- DDL 隐式提交，不能依靠事务恢复已删除的默认模式，必须先备份。
SET NAMES utf8mb4;
DROP PROCEDURE IF EXISTS rollback_sfjz_table_scroll_default;
DELIMITER $$
CREATE PROCEDURE rollback_sfjz_table_scroll_default()
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.tables
        WHERE table_schema = DATABASE() AND table_name = 'sys_table_column_default'
          AND table_type = 'BASE TABLE'
    ) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '回滚中止：请先选择数据库并确认系统默认基线表存在';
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
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '回滚中止：已有 scroll_mode 定义不匹配，不删除任何数据';
        END IF;

        DELETE FROM sys_table_column_default WHERE column_key = '__table_preference__';
        ALTER TABLE sys_table_column_default DROP COLUMN scroll_mode;
    END IF;
END$$
DELIMITER ;
CALL rollback_sfjz_table_scroll_default();
DROP PROCEDURE IF EXISTS rollback_sfjz_table_scroll_default;
