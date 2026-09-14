-- 工作联系单第九话题回滚脚本。
-- 安全约束：存在人工关联、忽略记录或忽略原因时中止，避免丢失来源处置结论。
-- sf_dqt_upload_record.process_status：2=已关联已有单，3=已忽略。
-- sf_work_contact_dqt_source.relation_type：2=人工关联来源关系。

DELIMITER $$

DROP PROCEDURE IF EXISTS `sp_sfjz_work_contact_dqt_resolution_rollback_check`$$
CREATE PROCEDURE `sp_sfjz_work_contact_dqt_resolution_rollback_check`()
BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.tables
        WHERE table_schema = DATABASE() AND table_name = 'sf_dqt_upload_record'
    ) THEN
        IF EXISTS (
            SELECT 1 FROM `sf_dqt_upload_record`
            WHERE `process_status` IN (2, 3) OR COALESCE(`ignore_reason`, '') <> ''
        ) THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = '回滚中止：已存在电气通人工关联或忽略记录，请先完成数据迁移';
        END IF;
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.tables
        WHERE table_schema = DATABASE() AND table_name = 'sf_work_contact_dqt_source'
    ) THEN
        IF EXISTS (
            SELECT 1 FROM `sf_work_contact_dqt_source`
            WHERE `relation_type` = 2
        ) THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = '回滚中止：已存在人工关联来源关系，请先完成数据迁移';
        END IF;
    END IF;
END$$

CALL `sp_sfjz_work_contact_dqt_resolution_rollback_check`()$$
DROP PROCEDURE `sp_sfjz_work_contact_dqt_resolution_rollback_check`$$

DELIMITER ;

SET @ddl := IF(
    (SELECT COUNT(1) FROM information_schema.columns
     WHERE table_schema = DATABASE() AND table_name = 'sf_dqt_upload_record' AND column_name = 'ignore_reason') = 1,
    'ALTER TABLE `sf_dqt_upload_record` DROP COLUMN `ignore_reason`',
    'SELECT 1'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @ddl := IF(
    (SELECT COUNT(1) FROM information_schema.tables
     WHERE table_schema = DATABASE() AND table_name = 'sf_work_contact_dqt_source') = 1,
    'ALTER TABLE `sf_work_contact_dqt_source` MODIFY COLUMN `relation_type` tinyint unsigned NOT NULL COMMENT ''关系类型：1据此创建；其他类型由后续话题扩展''',
    'SELECT 1'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
