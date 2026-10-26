-- 回滚会删除通知来源实际产品类型快照；执行前如需保留回填结果，应先导出 notice_id、source_product_type。
ALTER TABLE sf_witness_notice
  DROP COLUMN source_product_type;
