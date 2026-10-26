-- 厂内见证计划“是否越点”独立字段升级；可在同一数据库重复执行。
SET @is_over_point_column_count := (
  SELECT COUNT(*)
  FROM information_schema.columns
  WHERE table_schema = DATABASE()
    AND table_name = 'sf_internal_witness_plan'
    AND column_name = 'is_over_point'
);

SET @add_is_over_point_sql := IF(
  @is_over_point_column_count = 0,
  'ALTER TABLE sf_internal_witness_plan ADD COLUMN is_over_point tinyint unsigned NOT NULL DEFAULT 0 COMMENT ''是否越点（0否 1是）'' AFTER witness_result',
  'SELECT 1'
);
PREPARE add_is_over_point_stmt FROM @add_is_over_point_sql;
EXECUTE add_is_over_point_stmt;
DEALLOCATE PREPARE add_is_over_point_stmt;

-- 先迁移原“越点”，再收敛原“整改中”；重复执行不会改变新模型数据。
UPDATE sf_internal_witness_plan
SET witness_result = 1, is_over_point = 1
WHERE witness_result = 4;

UPDATE sf_internal_witness_plan
SET witness_result = 1, is_over_point = 0
WHERE witness_result = 3;

ALTER TABLE sf_internal_witness_plan
  MODIFY COLUMN witness_result tinyint unsigned DEFAULT NULL COMMENT '见证状态（1一次通过 2非一次通过）',
  MODIFY COLUMN is_over_point tinyint unsigned NOT NULL DEFAULT 0 COMMENT '是否越点（0否 1是）';

-- 用户已确认物理删除厂内专用字典的旧编码；共享 Java 枚举和供方数据不受影响。
DELETE d
FROM sf_dict_data d
JOIN sf_dict_type t ON t.dict_id = d.dict_id
WHERE t.dict_type = 'internal_witness_result'
  AND d.dict_value IN ('3', '4');

SELECT DATABASE() AS upgraded_database,
       (SELECT COUNT(*) FROM information_schema.columns
        WHERE table_schema = DATABASE() AND table_name = 'sf_internal_witness_plan'
          AND column_name = 'is_over_point' AND column_type = 'tinyint unsigned'
          AND is_nullable = 'NO' AND column_default = '0') AS valid_column_count,
       (SELECT COUNT(*) FROM sf_internal_witness_plan WHERE is_over_point NOT IN (0, 1)) AS invalid_flag_count,
       (SELECT COUNT(*) FROM sf_internal_witness_plan WHERE witness_result IN (3, 4)) AS legacy_result_count,
       (SELECT COUNT(*) FROM sf_dict_data d JOIN sf_dict_type t ON t.dict_id = d.dict_id
        WHERE t.dict_type = 'internal_witness_result' AND d.dict_value IN ('3', '4')) AS legacy_dict_count;

-- 默认回滚只回退应用代码并保留新增列，避免丢失独立越点数据。
-- 如必须完全回到旧模型，需先备份整表，再恢复字典3/4、将 is_over_point=1 映射为 witness_result=4，
-- 最后删除 is_over_point；该过程会丢失越点记录同时选择的见证状态，因此不提供自动破坏性回滚。
