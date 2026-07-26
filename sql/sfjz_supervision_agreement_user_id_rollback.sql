-- ----------------------------
-- 监造协议台账：supervisors / owner_names 字段语义回滚
-- 说明：仅还原注释；字段内容不可自动回滚（userId 串无法还原为姓名串），需人工处理。
-- 警告：如数据库中已写入 userId 数据，回滚后前端展示将出现数字而非姓名，需人工清理。
-- ----------------------------

ALTER TABLE `sf_supervision_agreement`
  MODIFY COLUMN `supervisors` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci
    NULL DEFAULT '' COMMENT '监理，多人用/分隔',
  MODIFY COLUMN `owner_names` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci
    NULL DEFAULT '' COMMENT '负责人，多人用/分隔';
