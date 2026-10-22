-- 修复四个业务菜单被工作流初始化脚本覆盖为流程配置页的问题。
-- 保留 URL、权限、角色授权、菜单 ID 和业务数据，仅恢复组件及显示状态。
-- 首次执行保留完整原记录；重复执行不覆盖备份、不刷新已修复记录的审计字段。
-- 使用 mysql 客户端执行，禁止 --force；回滚使用同日期 rollback 脚本。
CREATE TABLE IF NOT EXISTS bak_business_menu_route_20261022 LIKE sys_menu;

DELIMITER $$
DROP PROCEDURE IF EXISTS upgrade_business_menu_route_20261022$$
CREATE PROCEDURE upgrade_business_menu_route_20261022()
BEGIN
    DECLARE matched_count INT DEFAULT 0;
    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        RESIGNAL;
    END;

    START TRANSACTION;
    SELECT COUNT(*) INTO matched_count
    FROM sys_menu
    WHERE del_flag = '0' AND menu_type = 'C' AND parent_id = 0
      AND ((menu_id = 155 AND path IN ('quality-release', 'quality-monitor-release'))
        OR (menu_id = 156 AND path = 'rca')
        OR (menu_id = 157 AND path = 'witness-notice')
        OR (menu_id = 158 AND path = 'internal-witness-plan'))
    FOR UPDATE;
    IF matched_count <> 4 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '菜单 ID/路径/状态不符合预期，未执行修复';
    END IF;

    IF EXISTS (
        SELECT 1 FROM sys_menu
        WHERE menu_id IN (155, 156, 157, 158)
          AND (component IS NULL OR component NOT IN (
            'system/WorkflowConfig/index',
            CASE menu_id
              WHEN 155 THEN 'planManagement/qualityMonitorRelease/index'
              WHEN 156 THEN 'planManagement/rca/index'
              WHEN 157 THEN 'planManagement/witnessNotice/index'
              WHEN 158 THEN 'planManagement/internalWitnessPlan/index'
            END))
    ) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '菜单已绑定其他组件，未执行修复';
    END IF;

    SELECT COUNT(*) INTO matched_count
    FROM bak_business_menu_route_20261022
    WHERE menu_id IN (155, 156, 157, 158)
    FOR UPDATE;
    IF matched_count NOT IN (0, 4) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '首次备份已不完整，禁止用当前状态补齐备份';
    END IF;

    INSERT INTO bak_business_menu_route_20261022
    SELECT * FROM sys_menu WHERE menu_id IN (155, 156, 157, 158)
    ON DUPLICATE KEY UPDATE menu_id = VALUES(menu_id);

    UPDATE sys_menu
    SET component = CASE menu_id
          WHEN 155 THEN 'planManagement/qualityMonitorRelease/index'
          WHEN 156 THEN 'planManagement/rca/index'
          WHEN 157 THEN 'planManagement/witnessNotice/index'
          WHEN 158 THEN 'planManagement/internalWitnessPlan/index'
        END,
        visible = '0',
        update_by = 'codex-menu-route-20261022',
        update_time = NOW()
    WHERE menu_id IN (155, 156, 157, 158)
      AND (component = 'system/WorkflowConfig/index' OR NOT (visible <=> '0'));
    COMMIT;
END$$
CALL upgrade_business_menu_route_20261022()$$
DROP PROCEDURE upgrade_business_menu_route_20261022$$
DELIMITER ;

SELECT menu_id, menu_name, path, component, visible, perms, update_by, update_time
FROM sys_menu WHERE menu_id IN (155, 156, 157, 158) ORDER BY menu_id;
