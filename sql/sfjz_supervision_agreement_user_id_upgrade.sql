-- ----------------------------
-- 监造协议台账：supervisors / owner_names 字段语义变更
-- 说明：将 supervisors（监理）和 owner_names（负责人）的存储语义由"姓名/分隔字符串"
--       改为"userId/分隔字符串"，展示时由后端翻译为姓名；字段类型和长度保持兼容。
-- 历史数据：存量记录的 supervisors/owner_names 若非数字串，后端查询时按原始值降级展示。
-- ----------------------------

ALTER TABLE `sf_supervision_agreement`
  MODIFY COLUMN `supervisors` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci
    NULL DEFAULT '' COMMENT '监理人员userId列表，多userId用/分隔；后端翻译为姓名展示',
  MODIFY COLUMN `owner_names` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci
    NULL DEFAULT '' COMMENT '负责人userId列表，多userId用/分隔；后端翻译为姓名展示';
