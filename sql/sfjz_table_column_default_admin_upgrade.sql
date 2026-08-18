-- 表格默认设置管理员菜单与权限升级脚本（工单 04）
-- 约束：幂等创建菜单和按钮定义，不初始化列配置数据，不向普通角色授权。

SET NAMES utf8mb4;

DROP PROCEDURE IF EXISTS upgrade_sfjz_table_column_default_admin;
DELIMITER $$
CREATE PROCEDURE upgrade_sfjz_table_column_default_admin()
BEGIN
    DECLARE system_menu_count INT DEFAULT 0;
    DECLARE table_column_menu_count INT DEFAULT 0;
    DECLARE conflict_count INT DEFAULT 0;
    DECLARE edit_button_count INT DEFAULT 0;
    DECLARE reset_button_count INT DEFAULT 0;
    DECLARE system_menu_id BIGINT DEFAULT NULL;
    DECLARE table_column_menu_id BIGINT DEFAULT NULL;

    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        RESIGNAL;
    END;

    START TRANSACTION;

    SELECT COUNT(*), MAX(menu_id)
      INTO system_menu_count, system_menu_id
    FROM sys_menu
    WHERE menu_type = 'M' AND parent_id = 0 AND path = 'system';

    IF system_menu_count <> 1 THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = '系统管理根菜单不存在或不唯一，升级已中止';
    END IF;

    SELECT COUNT(*) INTO conflict_count
    FROM sys_menu
    WHERE (path = 'table-column'
        OR component <=> 'system/TableColumn/index'
        OR perms <=> 'system:tableColumn:list')
      AND NOT (
        menu_type = 'C'
        AND parent_id = system_menu_id
        AND path = 'table-column'
        AND component <=> 'system/TableColumn/index'
        AND perms <=> 'system:tableColumn:list'
      );

    IF conflict_count > 0 THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = '表格默认设置菜单标识与现有菜单冲突，升级已中止';
    END IF;

    SELECT COUNT(*), MAX(menu_id)
      INTO table_column_menu_count, table_column_menu_id
    FROM sys_menu
    WHERE menu_type = 'C'
      AND parent_id = system_menu_id
      AND path = 'table-column'
      AND component <=> 'system/TableColumn/index'
      AND perms <=> 'system:tableColumn:list';

    IF table_column_menu_count > 1 THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = '表格默认设置菜单存在重复记录，升级已中止';
    END IF;

    IF table_column_menu_count = 0 THEN
        INSERT INTO sys_menu (
          menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
          menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark
        ) VALUES (
          '表格默认设置', system_menu_id, 10, 'table-column', 'system/TableColumn/index', '', '', 1, 0,
          'C', '0', '0', 'system:tableColumn:list', 'table', 'admin', NOW(), '', NULL,
          '表格默认设置工单04'
        );
        SET table_column_menu_id = LAST_INSERT_ID();
    END IF;

    SELECT COUNT(*) INTO conflict_count
    FROM sys_menu
    WHERE perms <=> 'system:tableColumn:edit'
      AND NOT (menu_type = 'F' AND parent_id = table_column_menu_id);
    IF conflict_count > 0 THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = '表格默认设置编辑权限与现有菜单冲突，升级已中止';
    END IF;

    SELECT COUNT(*) INTO edit_button_count
    FROM sys_menu
    WHERE menu_type = 'F' AND parent_id = table_column_menu_id
      AND perms <=> 'system:tableColumn:edit';
    IF edit_button_count > 1 THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = '表格默认设置编辑权限存在重复记录，升级已中止';
    END IF;
    IF edit_button_count = 0 THEN
        INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
        VALUES ('表格默认设置编辑', table_column_menu_id, 1, '#', '', '', '', 1, 0, 'F', '0', '0', 'system:tableColumn:edit', '#', 'admin', NOW(), '', NULL, '表格默认设置工单04');
    END IF;

    SELECT COUNT(*) INTO conflict_count
    FROM sys_menu
    WHERE perms <=> 'system:tableColumn:reset'
      AND NOT (menu_type = 'F' AND parent_id = table_column_menu_id);
    IF conflict_count > 0 THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = '表格默认设置恢复权限与现有菜单冲突，升级已中止';
    END IF;

    SELECT COUNT(*) INTO reset_button_count
    FROM sys_menu
    WHERE menu_type = 'F' AND parent_id = table_column_menu_id
      AND perms <=> 'system:tableColumn:reset';
    IF reset_button_count > 1 THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = '表格默认设置恢复权限存在重复记录，升级已中止';
    END IF;
    IF reset_button_count = 0 THEN
        INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
        VALUES ('表格默认设置恢复', table_column_menu_id, 2, '#', '', '', '', 1, 0, 'F', '0', '0', 'system:tableColumn:reset', '#', 'admin', NOW(), '', NULL, '表格默认设置工单04');
    END IF;

    COMMIT;
END$$
DELIMITER ;

CALL upgrade_sfjz_table_column_default_admin();
DROP PROCEDURE IF EXISTS upgrade_sfjz_table_column_default_admin;

SELECT child.menu_id, child.parent_id, child.menu_name, child.path, child.component, child.perms, child.status
FROM sys_menu child
LEFT JOIN sys_menu parent ON parent.menu_id = child.parent_id
WHERE child.perms IN ('system:tableColumn:list', 'system:tableColumn:edit', 'system:tableColumn:reset')
ORDER BY child.parent_id, child.order_num;
