-- 开发库一级菜单图标：升级为 Ant Design 图标导出名。
-- 仅适用于 sfjzcms_dev；使用 mysql 客户端执行，禁止 --force。
-- 全批原态或完成态才允许执行；人工修改后的记录会阻止整批覆盖。
USE sfjzcms_dev;

DELIMITER $$
DROP PROCEDURE IF EXISTS upgrade_root_menu_icons_20261026$$
CREATE PROCEDURE upgrade_root_menu_icons_20261026()
BEGIN
    DECLARE matched_count INT DEFAULT 0;
    DECLARE original_count INT DEFAULT 0;
    DECLARE upgraded_count INT DEFAULT 0;
    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        DROP TEMPORARY TABLE IF EXISTS tmp_root_menu_icons_20261026;
        RESIGNAL;
    END;

    IF DATABASE() <> 'sfjzcms_dev' THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '仅允许在开发库 sfjzcms_dev 执行';
    END IF;

    -- 固化执行前快照；只使用会话临时表，不新增持久表或更改 sys_menu 结构。
    CREATE TEMPORARY TABLE tmp_root_menu_icons_20261026 (
        menu_id BIGINT PRIMARY KEY,
        path VARCHAR(200),
        menu_type CHAR(1),
        old_icon VARCHAR(100),
        old_update_by VARCHAR(64),
        old_update_time DATETIME,
        new_icon VARCHAR(100)
    );
    INSERT INTO tmp_root_menu_icons_20261026 VALUES
        (1, 'system', 'M', 'system', 'admin', '2026-07-28 16:44:20', 'ControlOutlined'),
        (141, 'workbench', 'C', 'dashboard', 'admin', '2026-07-16 14:25:57', 'DashboardOutlined'),
        (142, 'workflow-task', 'C', 'bell', 'admin', '2026-07-16 14:25:52', 'BellOutlined'),
        (143, 'basic-settings', 'M', 'setting', '', NULL, 'SettingOutlined'),
        (152, 'component-plan', 'C', '#', 'admin', '2026-09-21 10:51:14', 'AppstoreOutlined'),
        (153, 'nuclear-quality-plan', 'C', 'form', 'admin', '2026-09-21 10:50:41', 'FileProtectOutlined'),
        (154, 'supervision-agreement', 'C', 'profile', 'admin', '2026-07-09 16:35:51', 'FileDoneOutlined'),
        (155, 'quality-release', 'C', 'form', 'codex-menu-route-20261022', '2026-10-22 21:37:53', 'SafetyCertificateOutlined'),
        (156, 'rca', 'C', 'form', 'codex-menu-route-20261022', '2026-10-22 21:37:53', 'SearchOutlined'),
        (157, 'witness-notice', 'C', 'form', 'codex-menu-route-20261022', '2026-10-22 21:37:53', 'NotificationOutlined'),
        (158, 'internal-witness-plan', 'C', 'eye', 'codex-menu-route-20261022', '2026-10-22 21:37:53', 'EyeOutlined'),
        (169, 'production-schedule', 'C', '#', 'admin', '2026-09-21 10:51:04', 'ScheduleOutlined'),
        (189, 'cnnc-quality-plan-change', 'C', 'form', '', NULL, 'FileSyncOutlined'),
        (221, 'work-contact', 'C', '#', '', NULL, 'ContactsOutlined'),
        (264, 'knowledge-management', 'M', 'folder', 'tom', '2026-08-28 11:25:58', 'FolderOpenOutlined'),
        (273, 'supplier-witness-plan', 'C', 'form', 'admin', '2026-09-28 16:54:54', 'SolutionOutlined'),
        (313, 'statistics', 'C', '#', 'tom', '2026-09-29 13:44:19', 'BarChartOutlined');

    START TRANSACTION;
    -- 锁定全部未删除一级菜单，先校验完整清单，再统一校验原值。
    SELECT COUNT(*) INTO matched_count
    FROM sys_menu
    WHERE parent_id = 0 AND menu_type IN ('M', 'C') AND del_flag = '0'
    FOR UPDATE;
    IF matched_count <> 17 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '一级菜单清单已变化，停止操作';
    END IF;

    SELECT COUNT(*) INTO matched_count
    FROM sys_menu m
    JOIN tmp_root_menu_icons_20261026 b ON b.menu_id = m.menu_id
    WHERE m.parent_id = 0 AND m.del_flag = '0'
      AND m.path <=> b.path AND m.menu_type <=> b.menu_type;
    IF matched_count <> 17 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '菜单 ID/路径/类型不符合快照，停止操作';
    END IF;

    SELECT COUNT(*) INTO original_count
    FROM sys_menu m
    JOIN tmp_root_menu_icons_20261026 b ON b.menu_id = m.menu_id
    WHERE m.icon <=> b.old_icon
      AND m.update_by <=> b.old_update_by AND m.update_time <=> b.old_update_time;

    SELECT COUNT(*) INTO upgraded_count
    FROM sys_menu m
    JOIN tmp_root_menu_icons_20261026 b ON b.menu_id = m.menu_id
    WHERE m.icon <=> b.new_icon AND m.update_by = 'codex-menu-icons-20261026'
      AND m.update_time IS NOT NULL;

    IF original_count = 17 THEN
        UPDATE sys_menu m
        JOIN tmp_root_menu_icons_20261026 b ON b.menu_id = m.menu_id
        SET m.icon = b.new_icon, m.update_by = 'codex-menu-icons-20261026',
            m.update_time = NOW();
    ELSEIF upgraded_count <> 17 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '菜单图标或审计字段已变化，停止升级';
    END IF;
    COMMIT;
    DROP TEMPORARY TABLE tmp_root_menu_icons_20261026;
END$$
CALL upgrade_root_menu_icons_20261026()$$
DROP PROCEDURE upgrade_root_menu_icons_20261026$$
DELIMITER ;

SELECT menu_id, menu_name, path, icon, update_by, update_time
FROM sys_menu
WHERE parent_id = 0 AND menu_type IN ('M', 'C') AND del_flag = '0'
ORDER BY order_num, menu_id;
