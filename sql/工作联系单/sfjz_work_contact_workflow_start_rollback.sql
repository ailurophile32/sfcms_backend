-- 工作联系单示踪话题2回滚：只移除本话题新增的“发起流程”权限。
-- 已生成的流程实例引用该权限对应的业务入口，存在实例时禁止回滚权限且不删除任何流程数据。
DROP PROCEDURE IF EXISTS `rollback_work_contact_workflow_start`;

DELIMITER $$

CREATE PROCEDURE `rollback_work_contact_workflow_start`()
BEGIN
    IF EXISTS (
        SELECT 1
        FROM `sys_workflow_instance`
        WHERE `form_key` = 1
          AND `del_flag` = '0'
    ) THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = '工作联系单存在未删除的流程实例，禁止回滚发起流程权限';
    END IF;

    DELETE rm
    FROM `sys_role_menu` rm
    JOIN `sys_menu` m ON m.`menu_id` = rm.`menu_id`
    WHERE m.`perms` = 'workContact:internalContact:start'
      AND m.`parent_id` = 2011
      AND m.`remark` = 'migration:sfjz_work_contact_workflow_start:v1';

    DELETE FROM `sys_menu`
    WHERE `perms` = 'workContact:internalContact:start'
      AND `parent_id` = 2011
      AND `remark` = 'migration:sfjz_work_contact_workflow_start:v1';
END$$

DELIMITER ;

CALL `rollback_work_contact_workflow_start`();
DROP PROCEDURE IF EXISTS `rollback_work_contact_workflow_start`;
