-- 工作联系单一期：电气通待处理上传记录据此创建内部联系单草稿。
-- 约束：一条上传记录至多存在一条有效来源关系；多条上传记录可指向同一联系单。

CREATE TABLE IF NOT EXISTS `sf_work_contact_dqt_source` (
  `relation_id` bigint NOT NULL AUTO_INCREMENT COMMENT '来源关系ID',
  `upload_id` bigint NOT NULL COMMENT '电气通上传记录ID',
  `contact_id` bigint NOT NULL COMMENT '内部联系单ID',
  `relation_type` tinyint unsigned NOT NULL COMMENT '关系类型（1据此创建；其他类型由后续话题扩展）',
  `del_flag` varchar(20) NOT NULL DEFAULT '0' COMMENT '删除标记：0未删除，删除后写入本行自增主键值',
  `active_upload_id` bigint GENERATED ALWAYS AS (
    CASE WHEN `del_flag` = '0' THEN `upload_id` ELSE NULL END
  ) STORED COMMENT '有效上传记录唯一键',
  `create_by` varchar(64) DEFAULT '' COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_by` varchar(64) DEFAULT '' COMMENT '更新者',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`relation_id`),
  UNIQUE KEY `uk_sf_work_contact_dqt_active_upload` (`active_upload_id`),
  KEY `idx_sf_work_contact_dqt_contact` (`contact_id`, `del_flag`),
  KEY `idx_sf_work_contact_dqt_upload` (`upload_id`, `del_flag`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='工作联系单电气通来源关系';
