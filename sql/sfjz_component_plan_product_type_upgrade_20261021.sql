-- ------------------------------------------------------------
-- 部套件计划明细新增产品类型（MySQL 8.0）
-- 历史数据不推断、不回填，统一保留空字符串；补齐前不参与见证点匹配。
-- ------------------------------------------------------------

-- 执行前必须无结果；如已有同名字段，说明环境可能已执行过迁移，不得重复执行。
SELECT column_name, column_type, is_nullable, column_default
FROM information_schema.columns
WHERE table_schema = DATABASE()
  AND table_name = 'sf_component_plan_detail'
  AND column_name = 'product_type';

ALTER TABLE `sf_component_plan_detail`
  ADD COLUMN `product_type` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci
    NOT NULL DEFAULT '' COMMENT '产品类型' AFTER `job_no`;

-- 验证：字段应为 varchar(100)、NOT NULL、默认空字符串；历史数据仍为空。
SELECT column_name, column_type, is_nullable, column_default
FROM information_schema.columns
WHERE table_schema = DATABASE()
  AND table_name = 'sf_component_plan_detail'
  AND column_name = 'product_type';

SELECT COUNT(*) AS historical_blank_product_type_count
FROM `sf_component_plan_detail`
WHERE `product_type` = '';
