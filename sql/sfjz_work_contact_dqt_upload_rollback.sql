-- 工作联系单一期：电气通上传记录回滚脚本。
-- 安全约束：表内已产生来源记录时停止回滚，避免物理丢失待处理和来源资料。
SET @work_contact_menu_id := (SELECT `menu_id` FROM `sys_menu` WHERE `perms` = 'workContact:internalContact:list' OR `component` = 'workContact/index' OR (`menu_name` = '?????' AND `path` = 'work-contact') ORDER BY CASE WHEN `perms` = 'workContact:internalContact:list' OR `component` = 'workContact/index' THEN 0 ELSE 1 END, `menu_id` DESC LIMIT 1);
DELIMITER $$

DROP PROCEDURE IF EXISTS `sp_sfjz_dqt_upload_rollback_check`$$
CREATE PROCEDURE `sp_sfjz_dqt_upload_rollback_check`()
BEGIN
    IF EXISTS (
        SELECT 1
        FROM `information_schema`.`tables`
        WHERE `table_schema` = DATABASE() AND `table_name` = 'sf_dqt_upload_record'
    ) THEN
        IF EXISTS (SELECT 1 FROM `sf_dqt_upload_record`) THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = '回滚中止：电气通上传记录已产生数据，请先完成数据迁移或保留表结构';
        END IF;
    END IF;
END$$

CALL `sp_sfjz_dqt_upload_rollback_check`()$$
DROP PROCEDURE `sp_sfjz_dqt_upload_rollback_check`$$

DELIMITER ;

DELETE rm
FROM `sys_role_menu` rm
JOIN `sys_menu` m ON m.`menu_id` = rm.`menu_id`
WHERE m.`parent_id` = @work_contact_menu_id
  AND m.`remark` = 'migration:sfjz_work_contact_dqt_upload:v1'
  AND m.`perms` IN (
    'workContact:dqtUpload:list',
    'workContact:dqtUpload:query',
    'workContact:dqtUpload:add',
    'workContact:dqtUpload:edit',
    'workContact:dqtUpload:handle'
  );

DELETE FROM `sys_menu`
WHERE `parent_id` = @work_contact_menu_id
  AND `remark` = 'migration:sfjz_work_contact_dqt_upload:v1'
  AND `perms` IN (
    'workContact:dqtUpload:list',
    'workContact:dqtUpload:query',
    'workContact:dqtUpload:add',
    'workContact:dqtUpload:edit',
    'workContact:dqtUpload:handle'
  );

DROP TABLE IF EXISTS `sf_dqt_upload_record`;
