-- ----------------------------
-- 删除见证点模板表的 status 字段
-- 说明：根据业务需求，见证点模板不再需要状态字段。
-- 影响：移除 status 列及相关索引。
-- ----------------------------

-- 删除 status 字段
ALTER TABLE `sf_witness_point_template` DROP COLUMN `status`;

-- ----------------------------
-- 回滚 SQL
-- ----------------------------
-- ALTER TABLE `sf_witness_point_template`
-- ADD COLUMN `status` char(1) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '0' COMMENT '状态（0正常 1停用）'
-- AFTER `match_offset`;
