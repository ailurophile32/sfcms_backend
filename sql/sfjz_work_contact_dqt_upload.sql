-- 工作联系单一期：CMS 手工登记电气通待处理上传记录。
-- 约束：来源项目名称只按文本留痕，不自动匹配正式项目、联系单或流程任务。

CREATE TABLE IF NOT EXISTS `sf_dqt_upload_record` (
  `upload_id` bigint NOT NULL AUTO_INCREMENT COMMENT '电气通上传记录ID',
  `external_supervisor_name` varchar(100) NOT NULL COMMENT '外部监理名',
  `source_project_name` varchar(200) NOT NULL COMMENT '来源项目名称原始文本',
  `problem_description` text NOT NULL COMMENT '问题说明',
  `main_document_json` text NOT NULL COMMENT '唯一联系单主文档元数据JSON',
  `process_status` tinyint unsigned NOT NULL DEFAULT 0 COMMENT '处理状态（0待处理 1已创建内部单 2已关联已有单 3已忽略）',
  `uploader_user_id` bigint NOT NULL COMMENT '上传人用户ID',
  `uploader_name` varchar(100) NOT NULL COMMENT '上传人名称快照',
  `revision` int unsigned NOT NULL DEFAULT 0 COMMENT '乐观并发版本号',
  `del_flag` varchar(20) NOT NULL DEFAULT '0' COMMENT '删除标记：0未删除，删除后写入本行自增主键值',
  `remark` varchar(500) DEFAULT NULL COMMENT '备注',
  `create_by` varchar(64) DEFAULT '' COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '上传时间',
  `update_by` varchar(64) DEFAULT '' COMMENT '更新者',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`upload_id`),
  KEY `idx_sf_dqt_upload_status` (`del_flag`, `process_status`, `upload_id`),
  KEY `idx_sf_dqt_upload_uploader` (`uploader_user_id`, `process_status`, `del_flag`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='电气通上传记录';

SET @work_contact_menu_id := (SELECT `menu_id` FROM `sys_menu` WHERE `perms` = 'workContact:internalContact:list' OR `component` = 'workContact/index' OR (`menu_name` = '?????' AND `path` = 'work-contact') ORDER BY CASE WHEN `perms` = 'workContact:internalContact:list' OR `component` = 'workContact/index' THEN 0 ELSE 1 END, `menu_id` DESC LIMIT 1);

INSERT INTO `sys_menu` (
  `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`,
  `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`
)
SELECT '电气通上传列表', @work_contact_menu_id, 11, '#', '', '', '', 1, 0,
       'F', '0', '0', 'workContact:dqtUpload:list', '#', 'admin', sysdate(), '', NULL,
       'migration:sfjz_work_contact_dqt_upload:v1'
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'workContact:dqtUpload:list');

INSERT INTO `sys_menu` (
  `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`,
  `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`
)
SELECT '电气通上传查看', @work_contact_menu_id, 12, '#', '', '', '', 1, 0,
       'F', '0', '0', 'workContact:dqtUpload:query', '#', 'admin', sysdate(), '', NULL,
       'migration:sfjz_work_contact_dqt_upload:v1'
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'workContact:dqtUpload:query');

INSERT INTO `sys_menu` (
  `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`,
  `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`
)
SELECT '电气通手动上传', @work_contact_menu_id, 13, '#', '', '', '', 1, 0,
       'F', '0', '0', 'workContact:dqtUpload:add', '#', 'admin', sysdate(), '', NULL,
       'migration:sfjz_work_contact_dqt_upload:v1'
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'workContact:dqtUpload:add');

INSERT INTO `sys_menu` (
  `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`,
  `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`
)
SELECT '电气通上传修改', @work_contact_menu_id, 14, '#', '', '', '', 1, 0,
       'F', '0', '0', 'workContact:dqtUpload:edit', '#', 'admin', sysdate(), '', NULL,
       'migration:sfjz_work_contact_dqt_upload:v1'
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'workContact:dqtUpload:edit');

INSERT INTO `sys_menu` (
  `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`,
  `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`
)
SELECT '电气通上传处理', @work_contact_menu_id, 15, '#', '', '', '', 1, 0,
       'F', '0', '0', 'workContact:dqtUpload:handle', '#', 'admin', sysdate(), '', NULL,
       'migration:sfjz_work_contact_dqt_upload:v1'
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'workContact:dqtUpload:handle');

-- 权限由角色管理显式分配；待处理提醒从本表实时派生，不伪造流程任务。
