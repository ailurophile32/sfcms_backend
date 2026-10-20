-- SFCMS-199：已部署数据库允许 RCA 草稿保留未填写的业务必填项。
ALTER TABLE sf_rca_report
  MODIFY COLUMN project_name varchar(200) NULL COMMENT '项目名称',
  MODIFY COLUMN issue_category tinyint NULL DEFAULT NULL COMMENT '问题归类：0质量 1技术 2管理 3其他',
  MODIFY COLUMN issue_level tinyint NULL DEFAULT NULL COMMENT '问题等级：0一般 1重要',
  MODIFY COLUMN has_ncr tinyint NULL DEFAULT NULL COMMENT '是否有NCR：0否 1是',
  MODIFY COLUMN problem_description varchar(2000) NULL COMMENT '问题描述';
