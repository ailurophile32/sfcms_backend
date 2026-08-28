-- 客户管理员列表视图配置菜单回滚脚本（C09）
-- 只删除 remark='列表视图配置C09' 标记的本工单菜单、按钮及其角色关联。
-- 同路径但没有本工单标记的既有菜单不会被匹配，也不删除列配置表或配置数据。

SET NAMES utf8mb4;

DROP PROCEDURE IF EXISTS rollback_sfjz_table_column_view_admin;
DELIMITER $$
CREATE PROCEDURE rollback_sfjz_table_column_view_admin()
BEGIN
    DECLARE view_menu_count INT DEFAULT 0;
    DECLARE view_menu_id BIGINT DEFAULT NULL;

    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        RESIGNAL;
    END;

    START TRANSACTION;

    SELECT COUNT(*), MAX(menu_id)
      INTO view_menu_count, view_menu_id
    FROM sys_menu
    WHERE menu_type = 'C'
      AND menu_name = '列表视图配置'
      AND path = 'table-column-view'
      AND component <=> 'system/TableColumnView/index'
      AND perms <=> 'system:tableColumn:list'
      AND remark = '列表视图配置C09';

    IF view_menu_count > 1 THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = '列表视图配置菜单存在重复记录，回滚已中止';
    END IF;

    IF view_menu_count = 1 THEN
        DELETE FROM sys_role_menu
        WHERE menu_id IN (
            SELECT menu_id
            FROM sys_menu
            WHERE parent_id = view_menu_id
              AND menu_type = 'F'
              AND menu_name = '应用为系统默认'
              AND perms <=> 'system:tableColumn:edit'
              AND remark = '列表视图配置C09'
        ) OR menu_id = view_menu_id;

        DELETE FROM sys_menu
        WHERE parent_id = view_menu_id
          AND menu_type = 'F'
          AND menu_name = '应用为系统默认'
          AND perms <=> 'system:tableColumn:edit'
          AND remark = '列表视图配置C09';

        IF EXISTS (SELECT 1 FROM sys_menu WHERE parent_id = view_menu_id) THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = '列表视图配置菜单下存在非本工单子菜单，回滚已中止';
        END IF;

        DELETE FROM sys_menu
        WHERE menu_id = view_menu_id
          AND remark = '列表视图配置C09';
    END IF;

    COMMIT;
END$$
DELIMITER ;

CALL rollback_sfjz_table_column_view_admin();
DROP PROCEDURE IF EXISTS rollback_sfjz_table_column_view_admin;
