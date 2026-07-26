-- 工作联系单 P1 安全回滚。
-- 已使用的附件回执属于审计事实，存在时禁止删除结构。

DELIMITER $$

DROP PROCEDURE IF EXISTS sp_sfjz_work_contact_p1_security_rollback_check$$
CREATE PROCEDURE sp_sfjz_work_contact_p1_security_rollback_check()
BEGIN
  IF EXISTS (
    SELECT 1 FROM information_schema.tables
    WHERE table_schema = DATABASE() AND table_name = 'sf_work_contact_attachment_receipt'
  ) AND EXISTS (
    SELECT 1 FROM sf_work_contact_attachment_receipt
  ) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '回滚中止：存在工作联系单附件回执，不能删除归属审计数据';
  END IF;
END$$

CALL sp_sfjz_work_contact_p1_security_rollback_check()$$
DROP PROCEDURE sp_sfjz_work_contact_p1_security_rollback_check$$

DELIMITER ;

SET @ddl := IF(
  (SELECT COUNT(1) FROM information_schema.tables
   WHERE table_schema = DATABASE() AND table_name = 'sf_work_contact_attachment_receipt') = 1,
  'DROP TABLE sf_work_contact_attachment_receipt',
  'SELECT 1'
);
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
