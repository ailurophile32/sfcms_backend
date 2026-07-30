-- 回滚前禁止丢弃已产生的附件处理审计；审计永久保留。

DELIMITER $$

DROP PROCEDURE IF EXISTS `sp_sfjz_work_contact_dqt_attachment_audit_rollback_check`$$
CREATE PROCEDURE `sp_sfjz_work_contact_dqt_attachment_audit_rollback_check`()
BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.tables
        WHERE table_schema = DATABASE() AND table_name = 'sf_work_contact_dqt_source'
    ) AND EXISTS (
        SELECT 1 FROM `sf_work_contact_dqt_source`
        WHERE `attachment_action` IS NOT NULL
           OR `original_attachment_json` IS NOT NULL
           OR `result_attachment_json` IS NOT NULL
           OR `operator_user_id` IS NOT NULL
    ) THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = '回滚中止：已存在来源附件处理审计，审计须永久保留';
    END IF;
END$$

CALL `sp_sfjz_work_contact_dqt_attachment_audit_rollback_check`()$$
DROP PROCEDURE `sp_sfjz_work_contact_dqt_attachment_audit_rollback_check`$$

DELIMITER ;

ALTER TABLE `sf_work_contact_dqt_source`
    DROP COLUMN `operator_user_id`,
    DROP COLUMN `result_attachment_json`,
    DROP COLUMN `original_attachment_json`,
    DROP COLUMN `attachment_action`;
