-- ------------------------------------------------------------
-- 部套件计划明细产品类型字段回滚（MySQL 8.0）
-- 注意：回滚会物理删除已维护的产品类型，执行前必须备份并确认下列非空数据。
-- ------------------------------------------------------------

SELECT COUNT(*) AS non_blank_product_type_count
FROM `sf_component_plan_detail`
WHERE `product_type` <> '';

ALTER TABLE `sf_component_plan_detail`
  DROP COLUMN `product_type`;

-- 验证：应无结果。
SELECT column_name
FROM information_schema.columns
WHERE table_schema = DATABASE()
  AND table_name = 'sf_component_plan_detail'
  AND column_name = 'product_type';
