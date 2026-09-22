-- 知识库一次性数据同步：47.113.184.171，sfjzcms_dev -> sfjzcms。
-- 使用 mysql 批处理模式执行，禁止 --force；任一校验失败必须断开连接回滚。
-- 保留原主键；不覆盖现有业务数据，不修改表结构、权限、RCA、资料归档或迁移状态。
-- 修订表源库 del_flag 全为 0，目标和当前 Mapper 均无此业务字段，仅复制显式公共列。
SET NAMES utf8mb4;
SET SESSION group_concat_max_len=1048576;
SET SESSION innodb_lock_wait_timeout=15;
SET SESSION TRANSACTION ISOLATION LEVEL REPEATABLE READ;
CREATE TEMPORARY TABLE kb_sync_guard (ok INT NOT NULL CHECK (ok=1));
START TRANSACTION;
SELECT rule_id FROM sfjzcms.sys_form_code WHERE rule_code='KB_CODE' FOR UPDATE;
SELECT `document_id` FROM sfjzcms_dev.`sf_kb_document` ORDER BY `document_id` FOR SHARE;
SELECT `document_id` FROM sfjzcms.`sf_kb_document` ORDER BY `document_id` FOR UPDATE;
-- sf_kb_document 目标必须为空
INSERT INTO kb_sync_guard(ok) SELECT IF(((SELECT COUNT(*) FROM sfjzcms.`sf_kb_document`)=0),1,0);
SELECT `revision_id` FROM sfjzcms_dev.`sf_kb_document_revision` ORDER BY `revision_id` FOR SHARE;
SELECT `revision_id` FROM sfjzcms.`sf_kb_document_revision` ORDER BY `revision_id` FOR UPDATE;
-- sf_kb_document_revision 目标必须为空
INSERT INTO kb_sync_guard(ok) SELECT IF(((SELECT COUNT(*) FROM sfjzcms.`sf_kb_document_revision`)=0),1,0);
SELECT `tag_id` FROM sfjzcms_dev.`sf_kb_document_tag` ORDER BY `tag_id` FOR SHARE;
SELECT `tag_id` FROM sfjzcms.`sf_kb_document_tag` ORDER BY `tag_id` FOR UPDATE;
-- sf_kb_document_tag 目标必须为空
INSERT INTO kb_sync_guard(ok) SELECT IF(((SELECT COUNT(*) FROM sfjzcms.`sf_kb_document_tag`)=0),1,0);
SELECT `attachment_id` FROM sfjzcms_dev.`sf_kb_attachment` ORDER BY `attachment_id` FOR SHARE;
SELECT `attachment_id` FROM sfjzcms.`sf_kb_attachment` ORDER BY `attachment_id` FOR UPDATE;
-- sf_kb_attachment 目标必须为空
INSERT INTO kb_sync_guard(ok) SELECT IF(((SELECT COUNT(*) FROM sfjzcms.`sf_kb_attachment`)=0),1,0);
SELECT `audit_id` FROM sfjzcms_dev.`sf_kb_attachment_access_audit` ORDER BY `audit_id` FOR SHARE;
SELECT `audit_id` FROM sfjzcms.`sf_kb_attachment_access_audit` ORDER BY `audit_id` FOR UPDATE;
-- sf_kb_attachment_access_audit 目标必须为空
INSERT INTO kb_sync_guard(ok) SELECT IF(((SELECT COUNT(*) FROM sfjzcms.`sf_kb_attachment_access_audit`)=0),1,0);
-- sf_kb_document 源数据与核查快照一致
INSERT INTO kb_sync_guard(ok) SELECT IF(((SELECT COALESCE(SHA2(GROUP_CONCAT(SHA2(CAST(JSON_ARRAY(`document_id`,`document_no`,`title`,`document_type_value`,`document_type_label`,`business_version`,`dept_id`,`dept_name`,`publish_date`,`summary`,`content`,`product_type`,`job_no`,`witness_point`,`work_area`,`component_name`,`rca_report_id`,`rca_no`,`ncr_no`,`rca_status`,`current_revision_no`,`view_count`,`author_id`,`author_name`,`last_modified_by_id`,`last_modified_by_name`,`del_flag`,`deleted_by_id`,`deleted_by_name`,`delete_reason`,`deleted_time`,`create_by`,`create_time`,`update_by`,`update_time`) AS CHAR CHARACTER SET utf8mb4),256) ORDER BY `document_id` SEPARATOR ''),256),'EMPTY') FROM `sfjzcms_dev`.`sf_kb_document`)='618f7c91bc5f45624a6f3be4ee82f711edd6cd427d2e82e20b3d287942ce9222'),1,0);
-- sf_kb_document_revision 源数据与核查快照一致
INSERT INTO kb_sync_guard(ok) SELECT IF(((SELECT COALESCE(SHA2(GROUP_CONCAT(SHA2(CAST(JSON_ARRAY(`revision_id`,`document_id`,`revision_no`,`business_version`,`snapshot_json`,`diff_summary`,`change_note`,`revised_by_id`,`revised_by_name`,`create_by`,`create_time`) AS CHAR CHARACTER SET utf8mb4),256) ORDER BY `revision_id` SEPARATOR ''),256),'EMPTY') FROM `sfjzcms_dev`.`sf_kb_document_revision`)='a2ae28d3739d70d37f929907d2f9d656ed343eec20932152f00199fd5d839051'),1,0);
-- sf_kb_document_tag 源数据与核查快照一致
INSERT INTO kb_sync_guard(ok) SELECT IF(((SELECT COALESCE(SHA2(GROUP_CONCAT(SHA2(CAST(JSON_ARRAY(`tag_id`,`document_id`,`tag_name`,`del_flag`,`create_by`,`create_time`,`update_by`,`update_time`) AS CHAR CHARACTER SET utf8mb4),256) ORDER BY `tag_id` SEPARATOR ''),256),'EMPTY') FROM `sfjzcms_dev`.`sf_kb_document_tag`)='bcc04aebd49e71751607e951b5dbd0fbddd049b641edc628a275709df62c53ab'),1,0);
-- sf_kb_attachment 源数据与核查快照一致
INSERT INTO kb_sync_guard(ok) SELECT IF(((SELECT COALESCE(SHA2(GROUP_CONCAT(SHA2(CAST(JSON_ARRAY(`attachment_id`,`document_id`,`original_name`,`storage_name`,`physical_path`,`extension`,`mime_type`,`file_size`,`description`,`bind_status`,`uploaded_by_id`,`uploaded_by_name`,`del_flag`,`create_by`,`create_time`,`update_by`,`update_time`) AS CHAR CHARACTER SET utf8mb4),256) ORDER BY `attachment_id` SEPARATOR ''),256),'EMPTY') FROM `sfjzcms_dev`.`sf_kb_attachment`)='EMPTY'),1,0);
-- sf_kb_attachment_access_audit 源数据与核查快照一致
INSERT INTO kb_sync_guard(ok) SELECT IF(((SELECT COALESCE(SHA2(GROUP_CONCAT(SHA2(CAST(JSON_ARRAY(`audit_id`,`document_id`,`revision_no`,`attachment_id`,`operator_id`,`operator_name`,`operation_type`,`result_code`,`result_message`,`operate_time`) AS CHAR CHARACTER SET utf8mb4),256) ORDER BY `audit_id` SEPARATOR ''),256),'EMPTY') FROM `sfjzcms_dev`.`sf_kb_attachment_access_audit`)='EMPTY'),1,0);
-- 源修订无删除记录
INSERT INTO kb_sync_guard(ok) SELECT IF(((SELECT COUNT(*) FROM sfjzcms_dev.sf_kb_document_revision WHERE del_flag<>'0')=0),1,0);
-- 目标编号规则仍为同步前状态
INSERT INTO kb_sync_guard(ok) SELECT IF(((SELECT COUNT(*) FROM sfjzcms.sys_form_code WHERE rule_id=115 AND rule_code='KB_CODE' AND current_seq=1 AND current_period='2026' AND form_type=7 AND template='{PREFIX}-{YYYY}-{SEQ:5}' AND prefix='KB' AND seq_length=5 AND reset_cycle='每年' AND status='0' AND del_flag='0')=1),1,0);
-- RCA 来源关系匹配
INSERT INTO kb_sync_guard(ok) SELECT IF(((SELECT COUNT(*) FROM sfjzcms_dev.sf_kb_document d LEFT JOIN sfjzcms.sf_rca_report r ON r.report_id=d.rca_report_id AND r.report_no=d.rca_no WHERE d.rca_report_id IS NOT NULL AND r.report_id IS NULL)=0),1,0);
INSERT INTO sfjzcms.`sf_kb_document` (`document_id`,`document_no`,`title`,`document_type_value`,`document_type_label`,`business_version`,`dept_id`,`dept_name`,`publish_date`,`summary`,`content`,`product_type`,`job_no`,`witness_point`,`work_area`,`component_name`,`rca_report_id`,`rca_no`,`ncr_no`,`rca_status`,`current_revision_no`,`view_count`,`author_id`,`author_name`,`last_modified_by_id`,`last_modified_by_name`,`del_flag`,`deleted_by_id`,`deleted_by_name`,`delete_reason`,`deleted_time`,`create_by`,`create_time`,`update_by`,`update_time`)
SELECT `document_id`,`document_no`,`title`,`document_type_value`,`document_type_label`,`business_version`,`dept_id`,`dept_name`,`publish_date`,`summary`,`content`,`product_type`,`job_no`,`witness_point`,`work_area`,`component_name`,`rca_report_id`,`rca_no`,`ncr_no`,`rca_status`,`current_revision_no`,`view_count`,`author_id`,`author_name`,`last_modified_by_id`,`last_modified_by_name`,`del_flag`,`deleted_by_id`,`deleted_by_name`,`delete_reason`,`deleted_time`,`create_by`,`create_time`,`update_by`,`update_time` FROM sfjzcms_dev.`sf_kb_document`;
INSERT INTO sfjzcms.`sf_kb_document_revision` (`revision_id`,`document_id`,`revision_no`,`business_version`,`snapshot_json`,`diff_summary`,`change_note`,`revised_by_id`,`revised_by_name`,`create_by`,`create_time`)
SELECT `revision_id`,`document_id`,`revision_no`,`business_version`,`snapshot_json`,`diff_summary`,`change_note`,`revised_by_id`,`revised_by_name`,`create_by`,`create_time` FROM sfjzcms_dev.`sf_kb_document_revision`;
INSERT INTO sfjzcms.`sf_kb_document_tag` (`tag_id`,`document_id`,`tag_name`,`del_flag`,`create_by`,`create_time`,`update_by`,`update_time`)
SELECT `tag_id`,`document_id`,`tag_name`,`del_flag`,`create_by`,`create_time`,`update_by`,`update_time` FROM sfjzcms_dev.`sf_kb_document_tag`;
UPDATE sfjzcms.sys_form_code SET current_seq=26 WHERE rule_id=115 AND rule_code='KB_CODE' AND current_seq=1 AND current_period='2026';
-- sf_kb_document 全字段摘要验证
INSERT INTO kb_sync_guard(ok) SELECT IF(((SELECT COALESCE(SHA2(GROUP_CONCAT(SHA2(CAST(JSON_ARRAY(`document_id`,`document_no`,`title`,`document_type_value`,`document_type_label`,`business_version`,`dept_id`,`dept_name`,`publish_date`,`summary`,`content`,`product_type`,`job_no`,`witness_point`,`work_area`,`component_name`,`rca_report_id`,`rca_no`,`ncr_no`,`rca_status`,`current_revision_no`,`view_count`,`author_id`,`author_name`,`last_modified_by_id`,`last_modified_by_name`,`del_flag`,`deleted_by_id`,`deleted_by_name`,`delete_reason`,`deleted_time`,`create_by`,`create_time`,`update_by`,`update_time`) AS CHAR CHARACTER SET utf8mb4),256) ORDER BY `document_id` SEPARATOR ''),256),'EMPTY') FROM `sfjzcms`.`sf_kb_document`)='618f7c91bc5f45624a6f3be4ee82f711edd6cd427d2e82e20b3d287942ce9222'),1,0);
-- sf_kb_document_revision 全字段摘要验证
INSERT INTO kb_sync_guard(ok) SELECT IF(((SELECT COALESCE(SHA2(GROUP_CONCAT(SHA2(CAST(JSON_ARRAY(`revision_id`,`document_id`,`revision_no`,`business_version`,`snapshot_json`,`diff_summary`,`change_note`,`revised_by_id`,`revised_by_name`,`create_by`,`create_time`) AS CHAR CHARACTER SET utf8mb4),256) ORDER BY `revision_id` SEPARATOR ''),256),'EMPTY') FROM `sfjzcms`.`sf_kb_document_revision`)='a2ae28d3739d70d37f929907d2f9d656ed343eec20932152f00199fd5d839051'),1,0);
-- sf_kb_document_tag 全字段摘要验证
INSERT INTO kb_sync_guard(ok) SELECT IF(((SELECT COALESCE(SHA2(GROUP_CONCAT(SHA2(CAST(JSON_ARRAY(`tag_id`,`document_id`,`tag_name`,`del_flag`,`create_by`,`create_time`,`update_by`,`update_time`) AS CHAR CHARACTER SET utf8mb4),256) ORDER BY `tag_id` SEPARATOR ''),256),'EMPTY') FROM `sfjzcms`.`sf_kb_document_tag`)='bcc04aebd49e71751607e951b5dbd0fbddd049b641edc628a275709df62c53ab'),1,0);
-- sf_kb_attachment 全字段摘要验证
INSERT INTO kb_sync_guard(ok) SELECT IF(((SELECT COALESCE(SHA2(GROUP_CONCAT(SHA2(CAST(JSON_ARRAY(`attachment_id`,`document_id`,`original_name`,`storage_name`,`physical_path`,`extension`,`mime_type`,`file_size`,`description`,`bind_status`,`uploaded_by_id`,`uploaded_by_name`,`del_flag`,`create_by`,`create_time`,`update_by`,`update_time`) AS CHAR CHARACTER SET utf8mb4),256) ORDER BY `attachment_id` SEPARATOR ''),256),'EMPTY') FROM `sfjzcms`.`sf_kb_attachment`)='EMPTY'),1,0);
-- sf_kb_attachment_access_audit 全字段摘要验证
INSERT INTO kb_sync_guard(ok) SELECT IF(((SELECT COALESCE(SHA2(GROUP_CONCAT(SHA2(CAST(JSON_ARRAY(`audit_id`,`document_id`,`revision_no`,`attachment_id`,`operator_id`,`operator_name`,`operation_type`,`result_code`,`result_message`,`operate_time`) AS CHAR CHARACTER SET utf8mb4),256) ORDER BY `audit_id` SEPARATOR ''),256),'EMPTY') FROM `sfjzcms`.`sf_kb_attachment_access_audit`)='EMPTY'),1,0);
-- 下一流水号为 26
INSERT INTO kb_sync_guard(ok) SELECT IF(((SELECT current_seq FROM sfjzcms.sys_form_code WHERE rule_id=115)=26),1,0);
COMMIT;
SELECT 'KB_SYNC_COMMITTED' AS result;
