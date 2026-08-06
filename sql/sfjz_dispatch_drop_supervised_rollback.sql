-- 生产调度计划废弃“是否监造”字段回滚
-- 适用：已执行 sfjz_dispatch_drop_supervised_upgrade.sql 的 MySQL 8 环境。
-- 说明：将 is_supervised 恢复为原 NOT NULL DEFAULT 0 约束。
--       升级期间新导入产生的 NULL 行无原始业务值，回滚前统一补 0，避免 MODIFY NOT NULL 失败。

UPDATE `sf_dispatch_plan_detail`
SET `is_supervised` = 0
WHERE `is_supervised` IS NULL;

ALTER TABLE `sf_dispatch_plan_detail`
    MODIFY COLUMN `is_supervised` tinyint unsigned NOT NULL DEFAULT 0
    COMMENT '是否监造（0否 1是）';

SELECT '回滚完成：is_supervised 已恢复为 NOT NULL DEFAULT 0' AS result,
       COUNT(*)                                            AS total_rows
FROM `sf_dispatch_plan_detail`;
