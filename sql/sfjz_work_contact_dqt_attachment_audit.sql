-- 电气通据此新建反馈附件处理审计：保留/追加/替换的不可变快照。

SET @ddl := IF(
    (SELECT COUNT(1) FROM information_schema.columns
     WHERE table_schema = DATABASE() AND table_name = 'sf_work_contact_dqt_source' AND column_name = 'attachment_action') = 0,
    'ALTER TABLE `sf_work_contact_dqt_source` ADD COLUMN `attachment_action` varchar(32) DEFAULT NULL COMMENT ''来源附件处理结果'' AFTER `del_flag`',
    'SELECT 1'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @ddl := IF(
    (SELECT COUNT(1) FROM information_schema.columns
     WHERE table_schema = DATABASE() AND table_name = 'sf_work_contact_dqt_source' AND column_name = 'original_attachment_json') = 0,
    'ALTER TABLE `sf_work_contact_dqt_source` ADD COLUMN `original_attachment_json` text DEFAULT NULL COMMENT ''来源附件快照'' AFTER `attachment_action`',
    'SELECT 1'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @ddl := IF(
    (SELECT COUNT(1) FROM information_schema.columns
     WHERE table_schema = DATABASE() AND table_name = 'sf_work_contact_dqt_source' AND column_name = 'result_attachment_json') = 0,
    'ALTER TABLE `sf_work_contact_dqt_source` ADD COLUMN `result_attachment_json` text DEFAULT NULL COMMENT ''反馈附件结果快照'' AFTER `original_attachment_json`',
    'SELECT 1'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @ddl := IF(
    (SELECT COUNT(1) FROM information_schema.columns
     WHERE table_schema = DATABASE() AND table_name = 'sf_work_contact_dqt_source' AND column_name = 'operator_user_id') = 0,
    'ALTER TABLE `sf_work_contact_dqt_source` ADD COLUMN `operator_user_id` bigint DEFAULT NULL COMMENT ''附件处理操作人ID'' AFTER `result_attachment_json`',
    'SELECT 1'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
