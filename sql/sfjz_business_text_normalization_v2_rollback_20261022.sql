-- 回滚 20261022_business_text_v2（只回滚第二批，不影响 v1 批次的备份和数据）。
-- 仅恢复当前值仍等于迁移新值的单元格；迁移后被用户再次编辑的数据不会被覆盖。

SET @sf_text_batch := '20261022_business_text_v2';

DROP TEMPORARY TABLE IF EXISTS sf_business_text_rollback_result;
CREATE TEMPORARY TABLE sf_business_text_rollback_result (
    table_name varchar(64) NOT NULL,
    column_name varchar(64) NOT NULL,
    backup_count int NOT NULL,
    restored_this_run int NOT NULL,
    restored_or_already_old int NOT NULL,
    missing_row_count int NOT NULL,
    skipped_after_edit_count int NOT NULL
);

DELIMITER $$
DROP PROCEDURE IF EXISTS sf_rollback_business_text_v2_normalization$$
CREATE PROCEDURE sf_rollback_business_text_v2_normalization(IN requested_batch varchar(64))
BEGIN
    DECLARE finished int DEFAULT 0;
    DECLARE current_table varchar(64);
    DECLARE current_pk varchar(64);
    DECLARE current_column varchar(64);
    DECLARE restored_count int DEFAULT 0;
    DECLARE fields CURSOR FOR
        SELECT DISTINCT table_name, pk_name, column_name
        FROM sf_business_text_normalization_backup
        WHERE batch_id=requested_batch
        ORDER BY (column_name='active_key') DESC, table_name, column_name;
    DECLARE CONTINUE HANDLER FOR NOT FOUND SET finished = 1;
    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        RESIGNAL;
    END;

    IF NOT EXISTS (SELECT 1 FROM sf_business_text_normalization_backup WHERE batch_id=requested_batch)
    THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '未找到指定批次的业务文本规范化备份'; END IF;

    START TRANSACTION;
    OPEN fields;
    field_loop: LOOP
        FETCH fields INTO current_table, current_pk, current_column;
        IF finished = 1 THEN LEAVE field_loop; END IF;
        SET @rollback_sql := CONCAT(
            'UPDATE `', current_table, '` source JOIN sf_business_text_normalization_backup backup ',
            'ON backup.batch_id=? AND backup.table_name=''', current_table,
            ''' AND backup.column_name=''', current_column,
            ''' AND backup.pk_value=CAST(source.`', current_pk, '` AS CHAR) ',
            'SET source.`', current_column, '`=backup.old_value ',
            'WHERE BINARY source.`', current_column, '` <=> BINARY backup.new_value');
        PREPARE rollback_statement FROM @rollback_sql;
        SET @batch_parameter := requested_batch;
        EXECUTE rollback_statement USING @batch_parameter;
        SET restored_count = ROW_COUNT();
        DEALLOCATE PREPARE rollback_statement;

        SET @rollback_audit_sql := CONCAT(
            'SELECT COUNT(*), ',
            'SUM(source.`', current_pk, '` IS NULL), ',
            'SUM(source.`', current_pk, '` IS NOT NULL AND ',
            '(BINARY source.`', current_column, '` <=> BINARY backup.old_value)) ',
            'INTO @backup_count,@missing_count,@old_count ',
            'FROM sf_business_text_normalization_backup backup LEFT JOIN `', current_table, '` source ',
            'ON backup.pk_value=CAST(source.`', current_pk, '` AS CHAR) ',
            'WHERE backup.batch_id=? AND backup.table_name=''', current_table,
            ''' AND backup.column_name=''', current_column, '''');
        PREPARE audit_statement FROM @rollback_audit_sql;
        EXECUTE audit_statement USING @batch_parameter;
        DEALLOCATE PREPARE audit_statement;

        INSERT INTO sf_business_text_rollback_result
            (table_name, column_name, backup_count, restored_this_run,
             restored_or_already_old, missing_row_count, skipped_after_edit_count)
        VALUES (current_table, current_column, @backup_count, restored_count,
                @old_count, @missing_count, @backup_count - @old_count - @missing_count);
    END LOOP;
    CLOSE fields;
    COMMIT;
END$$
DELIMITER ;

CALL sf_rollback_business_text_v2_normalization(@sf_text_batch);
DROP PROCEDURE sf_rollback_business_text_v2_normalization;

SELECT table_name, column_name, backup_count, restored_this_run,
       restored_or_already_old, missing_row_count, skipped_after_edit_count
FROM sf_business_text_rollback_result
ORDER BY table_name, column_name;

-- 备份表和规范化函数与 v1 共用；需 v1、v2 均过回滚窗口后，才可按变更流程删除。
-- DROP TABLE sf_business_text_normalization_backup;
-- DROP FUNCTION sf_business_text_normalize_compact;
-- DROP FUNCTION sf_business_text_normalize_text;
