-- 只恢复本次改动的组件、显示状态和审计字段；不删除菜单、权限或业务数据。
-- 依赖 upgrade 脚本首次保留的 bak_business_menu_route_20261022，备份不可提前删除。
-- 修复字段或更新人不符合预期时停止；未涉及的菜单字段保持当前值，重复回滚不产生变化。
DELIMITER $$
DROP PROCEDURE IF EXISTS rollback_business_menu_route_20261022$$
CREATE PROCEDURE rollback_business_menu_route_20261022()
BEGIN
    DECLARE matched_count INT DEFAULT 0;
    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        RESIGNAL;
    END;

    START TRANSACTION;
    SELECT COUNT(*) INTO matched_count
    FROM sys_menu m
    JOIN bak_business_menu_route_20261022 b ON b.menu_id = m.menu_id
    WHERE m.menu_id IN (155, 156, 157, 158)
      AND m.path <=> b.path AND m.del_flag = '0'
      AND m.menu_type = 'C' AND m.parent_id = 0
    FOR UPDATE;
    IF matched_count <> 4 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '备份不完整或菜单身份已变化，停止回滚';
    END IF;

    SELECT COUNT(*) INTO matched_count
    FROM sys_menu m
    JOIN bak_business_menu_route_20261022 b ON b.menu_id = m.menu_id
    WHERE m.menu_id IN (155, 156, 157, 158)
      AND ((m.component <=> b.component AND m.visible <=> b.visible
            AND m.update_by <=> b.update_by AND m.update_time <=> b.update_time)
        OR (m.update_by = 'codex-menu-route-20261022' AND m.visible = '0'
            AND m.component = CASE m.menu_id
              WHEN 155 THEN 'planManagement/qualityMonitorRelease/index'
              WHEN 156 THEN 'planManagement/rca/index'
              WHEN 157 THEN 'planManagement/witnessNotice/index'
              WHEN 158 THEN 'planManagement/internalWitnessPlan/index'
            END));
    IF matched_count <> 4 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '菜单在修复后又被修改，停止回滚';
    END IF;

    UPDATE sys_menu m
    JOIN bak_business_menu_route_20261022 b ON b.menu_id = m.menu_id
    SET m.component = b.component, m.visible = b.visible,
        m.update_by = b.update_by, m.update_time = b.update_time
    WHERE m.menu_id IN (155, 156, 157, 158)
      AND m.update_by = 'codex-menu-route-20261022';
    COMMIT;
END$$
CALL rollback_business_menu_route_20261022()$$
DROP PROCEDURE rollback_business_menu_route_20261022$$
DELIMITER ;

SELECT menu_id, menu_name, path, component, visible, perms, update_by, update_time
FROM sys_menu WHERE menu_id IN (155, 156, 157, 158) ORDER BY menu_id;
