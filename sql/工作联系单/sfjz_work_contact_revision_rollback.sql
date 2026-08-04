-- ----------------------------
-- 工作联系单：回滚乐观并发版本号 revision 字段
-- ----------------------------

ALTER TABLE `sf_work_contact`
  DROP COLUMN `revision`;
