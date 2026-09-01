-- ----------------------------------------------------------------------
-- 问题知识库接入 RCA 来源升级脚本
-- 数据库：MySQL 8.0+
-- 约束：一篇 RCA 案例永久关联一条 RCA；同一 RCA 可形成多篇知识文档。
-- ----------------------------------------------------------------------

DELIMITER $$
DROP PROCEDURE IF EXISTS upgrade_sfjz_knowledge_base_rca$$
CREATE PROCEDURE upgrade_sfjz_knowledge_base_rca()
BEGIN
  IF NOT EXISTS (SELECT 1 FROM information_schema.columns
      WHERE table_schema = DATABASE() AND table_name = 'sf_kb_document' AND column_name = 'rca_report_id') THEN
    ALTER TABLE sf_kb_document ADD COLUMN rca_report_id bigint NULL COMMENT '来源RCA稳定ID' AFTER component_name;
  END IF;
  IF NOT EXISTS (SELECT 1 FROM information_schema.columns
      WHERE table_schema = DATABASE() AND table_name = 'sf_kb_document' AND column_name = 'rca_no') THEN
    ALTER TABLE sf_kb_document ADD COLUMN rca_no varchar(64) NULL COMMENT '来源RCA编号快照' AFTER rca_report_id;
  END IF;
  IF NOT EXISTS (SELECT 1 FROM information_schema.columns
      WHERE table_schema = DATABASE() AND table_name = 'sf_kb_document' AND column_name = 'ncr_no') THEN
    ALTER TABLE sf_kb_document ADD COLUMN ncr_no varchar(64) NULL COMMENT '来源NCR编号快照' AFTER rca_no;
  END IF;
  IF NOT EXISTS (SELECT 1 FROM information_schema.columns
      WHERE table_schema = DATABASE() AND table_name = 'sf_kb_document' AND column_name = 'rca_status') THEN
    ALTER TABLE sf_kb_document ADD COLUMN rca_status varchar(32) NULL COMMENT '来源RCA状态快照' AFTER ncr_no;
  END IF;
  IF NOT EXISTS (SELECT 1 FROM information_schema.statistics
      WHERE table_schema = DATABASE() AND table_name = 'sf_kb_document' AND index_name = 'idx_sf_kb_document_rca') THEN
    ALTER TABLE sf_kb_document ADD KEY idx_sf_kb_document_rca (rca_report_id, del_flag);
  END IF;
END$$
DELIMITER ;

CALL upgrade_sfjz_knowledge_base_rca();
DROP PROCEDURE upgrade_sfjz_knowledge_base_rca;

UPDATE sf_dict_data d
INNER JOIN sf_dict_type t ON t.dict_id = d.dict_id
SET d.remark = 'RCA案例仅关联已关闭且流程完成的RCA', d.update_time = SYSDATE()
WHERE t.dict_type = 'knowledge_document_type' AND d.dict_value = '0';
