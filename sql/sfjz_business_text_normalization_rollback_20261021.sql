-- 回滚 20261021_business_text_v1。
-- 仅恢复当前值仍等于迁移新值的单元格；迁移后被用户再次编辑的数据不会被覆盖。

SET @sf_text_batch := '20261021_business_text_v1';

DROP TEMPORARY TABLE IF EXISTS sf_business_text_rollback_result;
CREATE TEMPORARY TABLE sf_business_text_rollback_result (
    table_name varchar(64) NOT NULL,
    column_name varchar(64) NOT NULL,
    backup_count int NOT NULL,
    restored_count int NOT NULL
);

DELIMITER $$
DROP PROCEDURE IF EXISTS sf_rollback_business_text_normalization$$
CREATE PROCEDURE sf_rollback_business_text_normalization(IN requested_batch varchar(64))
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
            'WHERE BINARY CAST(source.`', current_column, '` AS CHAR) <=> BINARY backup.new_value');
        PREPARE rollback_statement FROM @rollback_sql;
        SET @batch_parameter := requested_batch;
        EXECUTE rollback_statement USING @batch_parameter;
        SET restored_count = ROW_COUNT();
        DEALLOCATE PREPARE rollback_statement;
        INSERT INTO sf_business_text_rollback_result
        SELECT current_table, current_column, COUNT(*), restored_count
        FROM sf_business_text_normalization_backup
        WHERE batch_id=requested_batch AND table_name=current_table AND column_name=current_column;
    END LOOP;
    CLOSE fields;
END$$
DELIMITER ;

START TRANSACTION;
CALL sf_rollback_business_text_normalization(@sf_text_batch);
COMMIT;
DROP PROCEDURE sf_rollback_business_text_normalization;

-- backup_count <> restored_count 表示部分单元格在迁移后再次编辑，脚本为防止覆盖而主动跳过。
SELECT table_name, column_name, backup_count, restored_count,
       backup_count - restored_count skipped_after_user_edit
FROM sf_business_text_rollback_result
ORDER BY table_name, column_name;

-- 完成人工核对并过回滚窗口后，才可按变更流程删除备份表和两个规范化函数。
-- DROP TABLE sf_business_text_normalization_backup;
-- DROP FUNCTION sf_business_text_normalize_compact;
-- DROP FUNCTION sf_business_text_normalize_text;
