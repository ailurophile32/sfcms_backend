-- 客户管理员列表视图配置菜单升级脚本（C09）
-- 约束：幂等创建独立菜单和应用按钮，复用现有权限，不初始化配置数据，不默认授权角色。
-- 所有权：remark='列表视图配置C09' 是重复执行和回滚识别本工单记录的唯一标记。

SET NAMES utf8mb4;

DROP PROCEDURE IF EXISTS upgrade_sfjz_table_column_view_admin;
DELIMITER $$
CREATE PROCEDURE upgrade_sfjz_table_column_view_admin()
BEGIN
    DECLARE system_menu_count INT DEFAULT 0;
    DECLARE view_menu_count INT DEFAULT 0;
    DECLARE apply_button_count INT DEFAULT 0;
    DECLARE conflict_count INT DEFAULT 0;
    DECLARE system_menu_id BIGINT DEFAULT NULL;
    DECLARE view_menu_id BIGINT DEFAULT NULL;
    DECLARE max_menu_id BIGINT DEFAULT 0;
    DECLARE next_menu_id BIGINT DEFAULT 0;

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
    WHERE (path = 'table-column-view'
        OR component <=> 'system/TableColumnView/index')
      AND NOT (
        menu_type = 'C'
        AND parent_id = system_menu_id
        AND menu_name = '列表视图配置'
        AND path = 'table-column-view'
        AND component <=> 'system/TableColumnView/index'
        AND perms <=> 'system:tableColumn:list'
        AND remark = '列表视图配置C09'
      );

    IF conflict_count > 0 THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = '列表视图配置菜单路径或组件与现有菜单冲突，升级已中止';
    END IF;

    SELECT COUNT(*), MAX(menu_id)
      INTO view_menu_count, view_menu_id
    FROM sys_menu
    WHERE menu_type = 'C'
      AND parent_id = system_menu_id
      AND menu_name = '列表视图配置'
      AND path = 'table-column-view'
      AND component <=> 'system/TableColumnView/index'
      AND perms <=> 'system:tableColumn:list'
      AND remark = '列表视图配置C09';

    IF view_menu_count > 1 THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = '列表视图配置菜单存在重复记录，升级已中止';
    END IF;

    IF view_menu_count = 0 THEN
        SELECT menu_id INTO max_menu_id
        FROM sys_menu
        ORDER BY menu_id DESC
        LIMIT 1
        FOR UPDATE;
        SET next_menu_id = max_menu_id + 1;

        INSERT INTO sys_menu (
          menu_id, menu_name, parent_id, order_num, path, component, query, route_name,
          is_frame, is_cache, menu_type, visible, status, perms, icon, create_by,
          create_time, update_by, update_time, remark
        ) VALUES (
          next_menu_id, '列表视图配置', system_menu_id, 11, 'table-column-view',
          'system/TableColumnView/index', '', '', 1, 0, 'C', '0', '0',
          'system:tableColumn:list', 'table', 'admin', NOW(), '', NULL,
          '列表视图配置C09'
        );
        SET view_menu_id = next_menu_id;
    END IF;

    SELECT COUNT(*) INTO conflict_count
    FROM sys_menu
    WHERE parent_id = view_menu_id
      AND (menu_name = '应用为系统默认'
        OR perms <=> 'system:tableColumn:edit')
      AND NOT (
        menu_type = 'F'
        AND menu_name = '应用为系统默认'
        AND perms <=> 'system:tableColumn:edit'
        AND remark = '列表视图配置C09'
      );

    IF conflict_count > 0 THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = '列表视图配置应用按钮与现有按钮冲突，升级已中止';
    END IF;

    SELECT COUNT(*) INTO apply_button_count
    FROM sys_menu
    WHERE menu_type = 'F'
      AND parent_id = view_menu_id
      AND menu_name = '应用为系统默认'
      AND perms <=> 'system:tableColumn:edit'
      AND remark = '列表视图配置C09';

    IF apply_button_count > 1 THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = '列表视图配置应用按钮存在重复记录，升级已中止';
    END IF;

    IF apply_button_count = 0 THEN
        SELECT menu_id INTO max_menu_id
        FROM sys_menu
        ORDER BY menu_id DESC
        LIMIT 1
        FOR UPDATE;
        SET next_menu_id = max_menu_id + 1;

        INSERT INTO sys_menu (
          menu_id, menu_name, parent_id, order_num, path, component, query, route_name,
          is_frame, is_cache, menu_type, visible, status, perms, icon, create_by,
          create_time, update_by, update_time, remark
        ) VALUES (
          next_menu_id, '应用为系统默认', view_menu_id, 1, '#', '', '', '',
          1, 0, 'F', '0', '0', 'system:tableColumn:edit', '#', 'admin', NOW(),
          '', NULL, '列表视图配置C09'
        );
    END IF;

    COMMIT;
END$$
DELIMITER ;

CALL upgrade_sfjz_table_column_view_admin();
DROP PROCEDURE IF EXISTS upgrade_sfjz_table_column_view_admin;

SELECT menu_id, parent_id, menu_name, path, component, perms, status, remark
FROM sys_menu
WHERE remark = '列表视图配置C09'
ORDER BY parent_id, order_num, menu_id;
