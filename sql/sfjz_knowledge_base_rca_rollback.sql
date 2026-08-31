-- ----------------------------------------------------------------------
-- 问题知识库 RCA 接缝安全回滚脚本
-- 保护：存在已关联 RCA 的知识文档时中止，避免静默丢失来源关系。
-- ----------------------------------------------------------------------

DELIMITER $$
DROP PROCEDURE IF EXISTS rollback_sfjz_knowledge_base_rca$$
CREATE PROCEDURE rollback_sfjz_knowledge_base_rca()
BEGIN
  IF EXISTS (SELECT 1 FROM information_schema.columns
      WHERE table_schema = DATABASE() AND table_name = 'sf_kb_document' AND column_name = 'rca_report_id') THEN
    SET @sfjz_rca_reference_count = 0;
    PREPARE count_rca_references FROM
      'SELECT COUNT(*) INTO @sfjz_rca_reference_count FROM sf_kb_document WHERE rca_report_id IS NOT NULL';
    EXECUTE count_rca_references;
    DEALLOCATE PREPARE count_rca_references;
    IF @sfjz_rca_reference_count > 0 THEN
      SIGNAL SQLSTATE '45000'
        SET MESSAGE_TEXT = '知识库已存在 RCA 关联，禁止自动删除关联列；请先完成数据归档和人工迁移评审';
    END IF;
  END IF;
  IF EXISTS (SELECT 1 FROM information_schema.statistics
      WHERE table_schema = DATABASE() AND table_name = 'sf_kb_document' AND index_name = 'idx_sf_kb_document_rca') THEN
    ALTER TABLE sf_kb_document DROP INDEX idx_sf_kb_document_rca;
  END IF;
  IF EXISTS (SELECT 1 FROM information_schema.columns
      WHERE table_schema = DATABASE() AND table_name = 'sf_kb_document' AND column_name = 'rca_status') THEN
    ALTER TABLE sf_kb_document DROP COLUMN rca_status;
  END IF;
  IF EXISTS (SELECT 1 FROM information_schema.columns
      WHERE table_schema = DATABASE() AND table_name = 'sf_kb_document' AND column_name = 'ncr_no') THEN
    ALTER TABLE sf_kb_document DROP COLUMN ncr_no;
  END IF;
  IF EXISTS (SELECT 1 FROM information_schema.columns
      WHERE table_schema = DATABASE() AND table_name = 'sf_kb_document' AND column_name = 'rca_no') THEN
    ALTER TABLE sf_kb_document DROP COLUMN rca_no;
  END IF;
  IF EXISTS (SELECT 1 FROM information_schema.columns
      WHERE table_schema = DATABASE() AND table_name = 'sf_kb_document' AND column_name = 'rca_report_id') THEN
    ALTER TABLE sf_kb_document DROP COLUMN rca_report_id;
  END IF;
END$$
DELIMITER ;

CALL rollback_sfjz_knowledge_base_rca();
DROP PROCEDURE rollback_sfjz_knowledge_base_rca;

UPDATE sf_dict_data d
INNER JOIN sf_dict_type t ON t.dict_id = d.dict_id
SET d.remark = 'RCA来源模块接入后启用创建入口', d.update_time = SYSDATE()
WHERE t.dict_type = 'knowledge_document_type' AND d.dict_value = '0';
