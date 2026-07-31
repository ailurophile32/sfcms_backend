-- 工作联系单示踪话题4回滚：仅移除本话题新增的终止入口。
-- 安全约束：存在运行中工作联系单流程时禁止回滚，避免管理员失去受控终止入口。

SET @work_contact_menu_id := (SELECT `menu_id` FROM `sys_menu` WHERE `perms` = 'workContact:internalContact:list' OR `component` = 'workContact/index' OR (`menu_name` = '?????' AND `path` = 'work-contact') ORDER BY CASE WHEN `perms` = 'workContact:internalContact:list' OR `component` = 'workContact/index' THEN 0 ELSE 1 END, `menu_id` DESC LIMIT 1);
DROP PROCEDURE IF EXISTS `rollback_work_contact_close_permission`;

DELIMITER $$

CREATE PROCEDURE `rollback_work_contact_close_permission`()
BEGIN
    IF EXISTS (
        SELECT 1
        FROM `sys_workflow_instance`
        WHERE `form_key` = 1
          AND `instance_status` = 0
          AND `del_flag` = '0'
    ) THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = '回滚中止：存在运行中工作联系单流程，禁止移除终止入口';
    END IF;

    DELETE rm
    FROM `sys_role_menu` rm
    JOIN `sys_menu` m ON m.`menu_id` = rm.`menu_id`
    WHERE m.`parent_id` = @work_contact_menu_id
      AND m.`remark` = 'migration:sfjz_work_contact_close_permission:v1'
      AND m.`perms` = 'workContact:internalContact:terminate';

    DELETE FROM `sys_menu`
    WHERE `parent_id` = @work_contact_menu_id
      AND `remark` = 'migration:sfjz_work_contact_close_permission:v1'
      AND `perms` = 'workContact:internalContact:terminate';
END$$

DELIMITER ;

CALL `rollback_work_contact_close_permission`();
DROP PROCEDURE `rollback_work_contact_close_permission`;
