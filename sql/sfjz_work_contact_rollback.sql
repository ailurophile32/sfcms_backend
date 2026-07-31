-- 工作联系单一期回滚脚本。
-- 安全约束：仅当工作联系单表无任何草稿或历史数据时允许删除表，避免回滚物理丢失业务台账。
SET @work_contact_menu_id := (SELECT `menu_id` FROM `sys_menu` WHERE `perms` = 'workContact:internalContact:list' OR `component` = 'workContact/index' OR (`menu_name` = '?????' AND `path` = 'work-contact') ORDER BY CASE WHEN `perms` = 'workContact:internalContact:list' OR `component` = 'workContact/index' THEN 0 ELSE 1 END, `menu_id` DESC LIMIT 1);
DELIMITER $$

DROP PROCEDURE IF EXISTS `sp_sfjz_work_contact_rollback_check`$$
CREATE PROCEDURE `sp_sfjz_work_contact_rollback_check`()
BEGIN
    IF EXISTS (SELECT 1 FROM `sf_work_contact`) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '回滚中止：工作联系单已产生数据，请先完成数据迁移或保留表结构';
    END IF;
END$$

CALL `sp_sfjz_work_contact_rollback_check`()$$
DROP PROCEDURE `sp_sfjz_work_contact_rollback_check`$$

DELIMITER ;

-- 仅在安全校验通过后删除本次新增权限、还原菜单并删除空表。

DELETE rm
FROM `sys_role_menu` rm
JOIN `sys_menu` m ON m.`menu_id` = rm.`menu_id`
WHERE m.`perms` IN (
  'workContact:internalContact:query',
  'workContact:internalContact:add',
  'workContact:internalContact:edit'
) AND m.`parent_id` = @work_contact_menu_id;

DELETE FROM `sys_menu`
WHERE `perms` IN (
  'workContact:internalContact:query',
  'workContact:internalContact:add',
  'workContact:internalContact:edit'
) AND `parent_id` = @work_contact_menu_id;

UPDATE `sys_menu`
SET `menu_name` = '工作联系单',
    `parent_id` = 0,
    `order_num` = 2,
    `path` = 'work-contact',
    `component` = 'system/WorkflowConfig/index',
    `query` = '',
    `route_name` = '',
    `is_frame` = 1,
    `is_cache` = 0,
    `menu_type` = 'C',
    `visible` = '1',
    `status` = '0',
    `perms` = '',
    `icon` = 'form',
    `update_by` = 'admin',
    `update_time` = sysdate(),
    `remark` = '工作流关联业务菜单'
WHERE `menu_id` = @work_contact_menu_id;

DROP TABLE IF EXISTS `sf_work_contact`;
