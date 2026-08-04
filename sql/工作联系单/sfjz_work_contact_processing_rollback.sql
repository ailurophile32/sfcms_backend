-- 工作联系单示踪话题3回滚：仅在未产生业务回复附件时移除新增字段。
DROP PROCEDURE IF EXISTS `rollback_work_contact_processing`;

DELIMITER $$

CREATE PROCEDURE `rollback_work_contact_processing`()
BEGIN
    IF EXISTS (
        SELECT 1
        FROM `sf_work_contact`
        WHERE `business_reply_attachment_json` IS NOT NULL
          AND `business_reply_attachment_json` NOT IN ('', '[]')
    ) THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = '回滚中止：工作联系单已产生业务回复附件，请先完成数据迁移';
    END IF;

    ALTER TABLE `sf_work_contact`
      DROP COLUMN `business_reply_attachment_json`;
END$$

DELIMITER ;

CALL `rollback_work_contact_processing`();
DROP PROCEDURE IF EXISTS `rollback_work_contact_processing`;
