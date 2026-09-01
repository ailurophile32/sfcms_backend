-- 工作联系单 P1 安全升级：附件上传归属回执。
-- 执行前应备份工作联系单相关数据。

CREATE TABLE IF NOT EXISTS sf_work_contact_attachment_receipt (
  receipt_id bigint NOT NULL AUTO_INCREMENT COMMENT '附件上传回执ID',
  file_name varchar(500) NOT NULL COMMENT '服务器文件路径',
  original_name varchar(255) NOT NULL COMMENT '原始文件名',
  file_size bigint unsigned NOT NULL COMMENT '文件大小（字节）',
  uploader_user_id bigint NOT NULL COMMENT '上传用户ID',
  uploader_name varchar(100) NOT NULL DEFAULT '' COMMENT '上传人名称快照',
  del_flag varchar(20) not null default '0' comment '删除标记：0未删除，删除后写入本行自增主键值',
  create_by varchar(64) NOT NULL DEFAULT '' COMMENT '创建者',
  create_time datetime NOT NULL COMMENT '创建时间',
  PRIMARY KEY (receipt_id),
  KEY idx_work_contact_attachment_receipt_owner (uploader_user_id, del_flag),
  KEY idx_work_contact_attachment_receipt_file (file_name(191))
) ENGINE=InnoDB COMMENT='工作联系单附件上传归属回执';
