-- 工作联系单第九话题：电气通上传记录人工关联既有联系单或忽略。
-- 约束：不新增工作联系单状态字段；忽略原因与来源备注分开保存，关系类型 2 仅表示人工关联已有单。

SET @ddl := IF(
    (SELECT COUNT(1) FROM information_schema.columns
     WHERE table_schema = DATABASE() AND table_name = 'sf_dqt_upload_record' AND column_name = 'ignore_reason') = 0,
    'ALTER TABLE `sf_dqt_upload_record` ADD COLUMN `ignore_reason` varchar(500) DEFAULT NULL COMMENT ''忽略原因'' AFTER `remark`',
    'SELECT 1'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @ddl := IF(
    (SELECT COUNT(1) FROM information_schema.tables
     WHERE table_schema = DATABASE() AND table_name = 'sf_work_contact_dqt_source') = 1,
    'ALTER TABLE `sf_work_contact_dqt_source` MODIFY COLUMN `relation_type` tinyint unsigned NOT NULL COMMENT ''关系类型（1据此创建，2关联已有单）''',
    'SELECT 1'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
