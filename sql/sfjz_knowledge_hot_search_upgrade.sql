-- 问题知识库热门搜索升级，MySQL 8.0+。
-- 只新增每日聚合表，不迁移业务数据；无用户标识、IP或逐次搜索明细。
-- 重复执行不覆盖已有数据。部署前核对同名表结构，已有不兼容表时停止并人工评审。
CREATE TABLE IF NOT EXISTS sf_kb_search_daily (
  stat_date date NOT NULL COMMENT '搜索统计日期',
  keyword varchar(100) NOT NULL COMMENT '去除首尾空白后的搜索词',
  search_count bigint unsigned NOT NULL DEFAULT 1 COMMENT '当日有效搜索次数',
  last_search_time datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '最近搜索时间',
  PRIMARY KEY (stat_date, keyword)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='问题知识库每日搜索词统计';
