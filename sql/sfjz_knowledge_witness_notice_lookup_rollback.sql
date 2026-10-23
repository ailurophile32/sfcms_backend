-- 回滚会删除新字段及其回填值；执行前如需保留本次新增的工序数据，应先导出 sf_kb_document.document_id、plan_process。
ALTER TABLE sf_kb_document
  DROP INDEX idx_kb_witness_lookup,
  DROP COLUMN plan_process;
