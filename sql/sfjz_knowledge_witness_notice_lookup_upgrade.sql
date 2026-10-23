-- 知识文档补充见证工序，用于见证通知按产品类型、工序、见证点精确查看。
ALTER TABLE sf_kb_document
  ADD COLUMN plan_process varchar(100) NULL COMMENT '见证工序名称或字典值' AFTER product_type,
  ADD INDEX idx_kb_witness_lookup (del_flag, plan_process, witness_point, product_type);

-- 仅从明确关联的 RCA 回填历史工序；其他旧文档保持 NULL，不参与三字段匹配。
UPDATE sf_kb_document d
JOIN sf_rca_report r ON r.report_id = d.rca_report_id AND r.del_flag = '0'
SET d.plan_process = NULLIF(TRIM(r.process_name), '')
WHERE d.del_flag = '0' AND d.plan_process IS NULL
  AND NULLIF(TRIM(r.process_name), '') IS NOT NULL;
