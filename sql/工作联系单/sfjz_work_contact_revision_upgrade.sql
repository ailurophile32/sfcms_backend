-- ----------------------------
-- 工作联系单：补充乐观并发版本号 revision 字段
-- 说明：修复部分环境 `sf_work_contact` 表缺失 `revision` 字段导致的草稿保存/修改操作 Unknown column 'revision' 异常。
-- ----------------------------

ALTER TABLE `sf_work_contact`
  ADD COLUMN `revision` int unsigned NOT NULL DEFAULT 0 COMMENT '乐观并发版本号' AFTER `del_flag`;
