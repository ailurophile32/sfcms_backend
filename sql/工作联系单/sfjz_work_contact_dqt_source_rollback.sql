-- 工作联系单一期：电气通来源关系回滚脚本。
-- 安全约束：已创建来源关系或已有“已创建内部单”记录时停止，避免丢失追溯关系。
DELIMITER $$

DROP PROCEDURE IF EXISTS `sp_sfjz_work_contact_dqt_source_rollback_check`$$
CREATE PROCEDURE `sp_sfjz_work_contact_dqt_source_rollback_check`()
BEGIN
    IF EXISTS (
        SELECT 1 FROM `information_schema`.`tables`
        WHERE `table_schema` = DATABASE() AND `table_name` = 'sf_work_contact_dqt_source'
    ) THEN
        IF EXISTS (SELECT 1 FROM `sf_work_contact_dqt_source`) THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = '回滚中止：电气通来源关系已产生数据，请先完成数据迁移或保留表结构';
        END IF;
    END IF;

    IF EXISTS (
        SELECT 1 FROM `information_schema`.`tables`
        WHERE `table_schema` = DATABASE() AND `table_name` = 'sf_dqt_upload_record'
    ) THEN
        IF EXISTS (
            SELECT 1 FROM `sf_dqt_upload_record`
            WHERE `process_status` = 1 AND `del_flag` = '0'
        ) THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = '回滚中止：已有电气通记录创建内部联系单，请先完成数据迁移';
        END IF;
    END IF;
END$$

CALL `sp_sfjz_work_contact_dqt_source_rollback_check`()$$
DROP PROCEDURE `sp_sfjz_work_contact_dqt_source_rollback_check`$$

DELIMITER ;

DROP TABLE IF EXISTS `sf_work_contact_dqt_source`;
