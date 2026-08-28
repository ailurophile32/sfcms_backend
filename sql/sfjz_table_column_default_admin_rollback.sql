-- 表格默认设置管理员菜单与权限回滚脚本（工单 04）
-- 只回滚本工单新增的菜单和按钮，不删除列配置表或任何配置数据。

SET NAMES utf8mb4;

DROP PROCEDURE IF EXISTS rollback_sfjz_table_column_default_admin;
DELIMITER $$
CREATE PROCEDURE rollback_sfjz_table_column_default_admin()
BEGIN
    DECLARE table_column_menu_count INT DEFAULT 0;
    DECLARE table_column_menu_id BIGINT DEFAULT NULL;

    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        RESIGNAL;
    END;

    START TRANSACTION;

    SELECT COUNT(*), MAX(menu_id)
      INTO table_column_menu_count, table_column_menu_id
    FROM sys_menu
    WHERE menu_type = 'C'
      AND path = 'table-column'
      AND component <=> 'system/TableColumn/index'
      AND perms <=> 'system:tableColumn:list';

    IF table_column_menu_count > 1 THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = '表格默认设置菜单存在重复记录，回滚已中止';
    END IF;

    IF table_column_menu_count = 1 THEN
        DELETE FROM sys_role_menu
        WHERE menu_id IN (
            SELECT menu_id FROM sys_menu
            WHERE parent_id = table_column_menu_id
              AND perms IN ('system:tableColumn:edit', 'system:tableColumn:reset')
              AND remark = '表格默认设置工单04'
        ) OR (
            menu_id = table_column_menu_id
            AND EXISTS (
                SELECT 1 FROM sys_menu
                WHERE menu_id = table_column_menu_id
                  AND remark = '表格默认设置工单04'
            )
        );

        DELETE FROM sys_menu
        WHERE parent_id = table_column_menu_id
          AND perms IN ('system:tableColumn:edit', 'system:tableColumn:reset')
          AND remark = '表格默认设置工单04';

        IF EXISTS (SELECT 1 FROM sys_menu WHERE parent_id = table_column_menu_id) THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = '表格默认设置菜单下存在非本工单子菜单，回滚已中止';
        END IF;

        DELETE FROM sys_menu
        WHERE menu_id = table_column_menu_id
          AND remark = '表格默认设置工单04';
    END IF;

    COMMIT;
END$$
DELIMITER ;

CALL rollback_sfjz_table_column_default_admin();
DROP PROCEDURE IF EXISTS rollback_sfjz_table_column_default_admin;
