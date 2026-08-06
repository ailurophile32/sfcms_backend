-- 生产调度计划废弃“是否监造”字段增量升级
-- 适用：已建 sf_dispatch_plan_detail 的 MySQL 8 环境。
-- 说明：客户不再用监造与否决定厂内见证范围，本字段停用。
--       为保留历史数据兼容性，仅保留列并放开 NOT NULL 约束，不删除列、不改动存量数据。
--       升级后新导入/新建明细该列写 NULL，页面与下游查询不再读取该字段。

ALTER TABLE `sf_dispatch_plan_detail`
    MODIFY COLUMN `is_supervised` tinyint unsigned NULL DEFAULT NULL
    COMMENT '是否监造（已废弃，保留历史数据；0否 1是）';

SELECT '升级完成：is_supervised 已放开为可空' AS result,
       COUNT(*)                              AS total_rows,
       SUM(is_supervised IS NULL)            AS null_rows
FROM `sf_dispatch_plan_detail`;
