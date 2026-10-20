-- 先确认不存在缺字段草稿：如存在，需补全或导出后清理；直接恢复 NOT NULL 会失败。
SELECT report_id, report_no FROM sf_rca_report
WHERE project_name IS NULL OR issue_category IS NULL OR issue_level IS NULL
   OR has_ncr IS NULL OR problem_description IS NULL;

-- 上述查询返回 0 行后执行。保留原表定义中的数值默认值。
ALTER TABLE sf_rca_report
  MODIFY COLUMN project_name varchar(200) NOT NULL COMMENT '项目名称',
  MODIFY COLUMN issue_category tinyint NOT NULL DEFAULT 0 COMMENT '问题归类：0质量 1技术 2管理 3其他',
  MODIFY COLUMN issue_level tinyint NOT NULL DEFAULT 0 COMMENT '问题等级：0一般 1重要',
  MODIFY COLUMN has_ncr tinyint NOT NULL DEFAULT 0 COMMENT '是否有NCR：0否 1是',
  MODIFY COLUMN problem_description varchar(2000) NOT NULL COMMENT '问题描述';
