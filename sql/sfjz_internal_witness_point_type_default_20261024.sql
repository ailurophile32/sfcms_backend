-- 厂内见证计划见证类型默认值升级（开发库 sfjzcms_dev 与 test 库 sfjzcms 执行同一份脚本）。
-- 可重复执行：历史空值只会补一次，字段定义重复修改结果一致。

UPDATE `sf_internal_witness_plan`
SET `witness_point_type` = 'W'
WHERE TRIM(COALESCE(`witness_point_type`, '')) = '';

ALTER TABLE `sf_internal_witness_plan`
  MODIFY COLUMN `witness_point_type` varchar(10) NOT NULL DEFAULT 'W'
  COMMENT '见证类型：默认W；W/H/R可手工维护；核电/监造协议来源允许保留带入值';

-- 验证字段定义及历史空值。
SELECT `TABLE_SCHEMA`, `COLUMN_TYPE`, `IS_NULLABLE`, `COLUMN_DEFAULT`, `COLUMN_COMMENT`
FROM `information_schema`.`COLUMNS`
WHERE `TABLE_NAME` = 'sf_internal_witness_plan'
  AND `COLUMN_NAME` = 'witness_point_type'
  AND `TABLE_SCHEMA` = DATABASE();

SELECT COUNT(*) AS `blank_witness_point_type_count`
FROM `sf_internal_witness_plan`
WHERE TRIM(COALESCE(`witness_point_type`, '')) = '';

-- 回滚只恢复字段默认值和注释；已补为 W 的历史数据继续保留，避免误回退真实 W。
