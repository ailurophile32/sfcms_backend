-- 回滚联系号码容量；任何超长存量号码均阻止回滚，不截断数据。
-- 在目标业务库执行；MySQL DDL 隐式提交，请在维护窗口暂停号码写入。
-- 只处理 sys_user.phonenumber / sys_dept.phone，不修改号码内容和唯一性规则。
SET NAMES utf8mb4;
DROP PROCEDURE IF EXISTS sp_sfjz_contact_phone_rollback;
DELIMITER $$
CREATE PROCEDURE sp_sfjz_contact_phone_rollback()
BEGIN
    -- 先检查两个字段，避免缺表、类型漂移或意外缩容时只改了一端。
    IF (SELECT COUNT(*) FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE()
          AND ((TABLE_NAME = 'sys_user' AND COLUMN_NAME = 'phonenumber')
            OR (TABLE_NAME = 'sys_dept' AND COLUMN_NAME = 'phone'))
          AND DATA_TYPE = 'varchar' AND CHARACTER_MAXIMUM_LENGTH IN (11, 50)
          AND EXTRA = '') <> 2 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '联系号码字段结构与迁移前提不一致，请先核对字段定义';
    END IF;
    IF EXISTS (SELECT 1 FROM sys_user WHERE CHAR_LENGTH(phonenumber) > 11)
       OR EXISTS (SELECT 1 FROM sys_dept WHERE CHAR_LENGTH(phone) > 11) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '存在超过11字符的联系号码，回滚已中止，请保留扩容后的字段';
    END IF;
    SELECT IF(CHARACTER_MAXIMUM_LENGTH = 50,
        CONCAT('ALTER TABLE `sys_user` MODIFY COLUMN `phonenumber` VARCHAR(11)',
            ' CHARACTER SET ', CHARACTER_SET_NAME, ' COLLATE ', COLLATION_NAME,
            IF(IS_NULLABLE = 'YES', ' NULL', ' NOT NULL'),
            IF(COLUMN_DEFAULT IS NULL, IF(IS_NULLABLE = 'YES', ' DEFAULT NULL', ''),
                CONCAT(' DEFAULT ', QUOTE(COLUMN_DEFAULT))),
            ' COMMENT ', QUOTE(COLUMN_COMMENT)),
        'SELECT ''sys_user.phonenumber 已为 11 字符，跳过'' AS migration_status')
        INTO @sfjz_contact_phone_ddl
        FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_user' AND COLUMN_NAME = 'phonenumber';
    PREPARE sfjz_contact_phone_stmt FROM @sfjz_contact_phone_ddl;
    EXECUTE sfjz_contact_phone_stmt;
    DEALLOCATE PREPARE sfjz_contact_phone_stmt;
    SELECT IF(CHARACTER_MAXIMUM_LENGTH = 50,
        CONCAT('ALTER TABLE `sys_dept` MODIFY COLUMN `phone` VARCHAR(11)',
            ' CHARACTER SET ', CHARACTER_SET_NAME, ' COLLATE ', COLLATION_NAME,
            IF(IS_NULLABLE = 'YES', ' NULL', ' NOT NULL'),
            IF(COLUMN_DEFAULT IS NULL, IF(IS_NULLABLE = 'YES', ' DEFAULT NULL', ''),
                CONCAT(' DEFAULT ', QUOTE(COLUMN_DEFAULT))),
            ' COMMENT ', QUOTE(COLUMN_COMMENT)),
        'SELECT ''sys_dept.phone 已为 11 字符，跳过'' AS migration_status')
        INTO @sfjz_contact_phone_ddl
        FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_dept' AND COLUMN_NAME = 'phone';
    PREPARE sfjz_contact_phone_stmt FROM @sfjz_contact_phone_ddl;
    EXECUTE sfjz_contact_phone_stmt;
    DEALLOCATE PREPARE sfjz_contact_phone_stmt;
END$$
DELIMITER ;
CALL sp_sfjz_contact_phone_rollback();
DROP PROCEDURE sp_sfjz_contact_phone_rollback;

SELECT TABLE_NAME, COLUMN_NAME, COLUMN_TYPE, IS_NULLABLE, COLUMN_DEFAULT, COLUMN_COMMENT
FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA = DATABASE()
  AND ((TABLE_NAME = 'sys_user' AND COLUMN_NAME = 'phonenumber')
    OR (TABLE_NAME = 'sys_dept' AND COLUMN_NAME = 'phone'));
