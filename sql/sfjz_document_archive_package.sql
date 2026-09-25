-- 资料归档管理初始化脚本
-- 适用版本：MySQL 8.0 / InnoDB / utf8mb4
-- 说明：
-- 1. 仅初始化资料包、见证点归档目录、归档附件三张业务表，以及菜单和按钮权限。
-- 2. 逻辑删除字段 del_flag：0 表示未删除；删除时写入本行主键值，用于释放唯一键。
-- 3. 可重复执行；业务表不做自动回滚删除，避免误删已产生归档数据。

SET NAMES utf8mb4;

START TRANSACTION;

-- ----------------------------
-- 资料包主表
-- ----------------------------
CREATE TABLE IF NOT EXISTS `sf_document_archive_package` (
  `package_id` bigint NOT NULL AUTO_INCREMENT COMMENT '资料包ID',
  `internal_plan_id` bigint NOT NULL COMMENT '来源厂内见证计划ID',
  `job_no` varchar(100) NOT NULL COMMENT '工号',
  `project_name` varchar(200) NOT NULL DEFAULT '' COMMENT '项目名称快照',
  `project_type` tinyint unsigned NOT NULL DEFAULT '0' COMMENT '项目类型（0常规 1核电）',
  `equipment_type` varchar(100) NOT NULL DEFAULT '' COMMENT '设备类型值或名称快照',
  `component_name` varchar(200) NOT NULL DEFAULT '' COMMENT '部件名称快照',
  `plan_start_date` date DEFAULT NULL COMMENT '见证计划开始日期',
  `plan_end_date` date DEFAULT NULL COMMENT '见证计划结束日期',
  `witness_point_count` int unsigned NOT NULL DEFAULT '0' COMMENT '应归档见证点数',
  `expected_file_count` int unsigned NOT NULL DEFAULT '0' COMMENT '应上传资料数',
  `uploaded_file_count` int unsigned NOT NULL DEFAULT '0' COMMENT '已上传资料数',
  `completion_rate` decimal(5,2) NOT NULL DEFAULT '0.00' COMMENT '完成度百分比',
  `missing_item_count` int unsigned NOT NULL DEFAULT '0' COMMENT '待上传项数量',
  `status` tinyint unsigned NOT NULL DEFAULT '0' COMMENT '资料包状态（0归档中 1已完成 2已交付）',
  `last_upload_time` datetime DEFAULT NULL COMMENT '最近上传时间',
  `last_package_time` datetime DEFAULT NULL COMMENT '最近打包下载时间',
  `last_export_time` datetime DEFAULT NULL COMMENT '最近清单导出时间',
  `delivered_time` datetime DEFAULT NULL COMMENT '交付时间',
  `delivered_by_id` bigint DEFAULT NULL COMMENT '交付人用户ID',
  `delivered_by_name` varchar(100) DEFAULT NULL COMMENT '交付人名称快照',
  `del_flag` varchar(20) NOT NULL DEFAULT '0' COMMENT '删除标记：0未删除，删除后写入本行自增主键值',
  `create_by` varchar(64) NOT NULL DEFAULT '' COMMENT '创建者',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by` varchar(64) NOT NULL DEFAULT '' COMMENT '更新者',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `remark` varchar(500) DEFAULT NULL COMMENT '备注',
  PRIMARY KEY (`package_id`),
  UNIQUE KEY `uk_sf_dap_internal_plan` (`internal_plan_id`, `del_flag`),
  UNIQUE KEY `uk_sf_dap_job` (`job_no`, `del_flag`),
  KEY `idx_sf_dap_list` (`del_flag`, `project_type`, `equipment_type`, `create_time`, `package_id`),
  KEY `idx_sf_dap_created` (`del_flag`, `create_time`, `package_id`),
  KEY `idx_sf_dap_status` (`del_flag`, `status`, `package_id`),
  KEY `idx_sf_dap_project` (`del_flag`, `project_name`, `package_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='资料归档管理-资料包';

-- ----------------------------
-- 见证点归档目录表
-- ----------------------------
CREATE TABLE IF NOT EXISTS `sf_document_archive_point` (
  `point_id` bigint NOT NULL AUTO_INCREMENT COMMENT '见证点归档目录ID',
  `package_id` bigint NOT NULL COMMENT '资料包ID',
  `internal_plan_id` bigint NOT NULL COMMENT '来源厂内见证计划ID',
  `witness_point_code` varchar(100) NOT NULL DEFAULT '' COMMENT '见证点编码或字典值快照',
  `witness_point_name` varchar(200) NOT NULL DEFAULT '' COMMENT '见证点名称快照',
  `witness_point_type` varchar(10) NOT NULL DEFAULT '' COMMENT '独立见证类型（W/H/R）；历史数据可能为合并串',
  `source_point_name` varchar(255) NOT NULL DEFAULT '' COMMENT '客户来源快照',
  `plan_process` varchar(100) NOT NULL DEFAULT '' COMMENT '工序快照',
  `planned_witness_date` date DEFAULT NULL COMMENT '计划见证日期',
  `expected_file_count` int unsigned NOT NULL DEFAULT '1' COMMENT '预期资料数',
  `uploaded_file_count` int unsigned NOT NULL DEFAULT '0' COMMENT '已上传资料数',
  `missing_item_note` varchar(500) DEFAULT NULL COMMENT '缺失资料说明',
  `sort_order` int unsigned NOT NULL DEFAULT '0' COMMENT '排序',
  `status` tinyint unsigned NOT NULL DEFAULT '0' COMMENT '目录状态（0待上传 1部分上传 2已完成）',
  `del_flag` varchar(20) NOT NULL DEFAULT '0' COMMENT '删除标记：0未删除，删除后写入本行自增主键值',
  `create_by` varchar(64) NOT NULL DEFAULT '' COMMENT '创建者',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by` varchar(64) NOT NULL DEFAULT '' COMMENT '更新者',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `remark` varchar(500) DEFAULT NULL COMMENT '备注',
  PRIMARY KEY (`point_id`),
  KEY `idx_sf_dap_point_package` (`package_id`, `del_flag`, `sort_order`, `point_id`),
  KEY `idx_sf_dap_point_source` (`internal_plan_id`, `del_flag`, `point_id`),
  KEY `idx_sf_dap_point_status` (`package_id`, `del_flag`, `status`, `point_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='资料归档管理-见证点目录';

-- ----------------------------
-- 归档附件表
-- ----------------------------
CREATE TABLE IF NOT EXISTS `sf_document_archive_attachment` (
  `attachment_id` bigint NOT NULL AUTO_INCREMENT COMMENT '归档附件ID',
  `package_id` bigint NOT NULL COMMENT '资料包ID',
  `point_id` bigint DEFAULT NULL COMMENT '见证点归档目录ID，其他资料为空',
  `attachment_category` tinyint unsigned NOT NULL DEFAULT '0' COMMENT '附件分类（0见证点资料 1其他资料）',
  `original_name` varchar(255) NOT NULL COMMENT '原文件名',
  `storage_name` varchar(255) NOT NULL COMMENT '服务端文件名',
  `preview_file_name` varchar(255) DEFAULT NULL COMMENT '预览文件名',
  `extension` varchar(20) NOT NULL DEFAULT '' COMMENT '文件扩展名',
  `mime_type` varchar(150) NOT NULL DEFAULT '' COMMENT 'MIME类型',
  `file_size` bigint unsigned NOT NULL DEFAULT '0' COMMENT '文件大小（字节）',
  `uploaded_by_id` bigint NOT NULL COMMENT '上传人用户ID',
  `uploaded_by_name` varchar(100) NOT NULL DEFAULT '' COMMENT '上传人名称快照',
  `uploaded_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '上传时间',
  `upload_status` tinyint unsigned NOT NULL DEFAULT '1' COMMENT '上传状态（0临时 1已绑定 2失败）',
  `del_flag` varchar(20) NOT NULL DEFAULT '0' COMMENT '删除标记：0未删除，删除后写入本行自增主键值',
  `create_by` varchar(64) NOT NULL DEFAULT '' COMMENT '创建者',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_by` varchar(64) NOT NULL DEFAULT '' COMMENT '更新者',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `remark` varchar(500) DEFAULT NULL COMMENT '备注',
  PRIMARY KEY (`attachment_id`),
  UNIQUE KEY `uk_sf_daa_storage` (`storage_name`, `del_flag`),
  KEY `idx_sf_daa_package` (`package_id`, `del_flag`, `attachment_category`, `attachment_id`),
  KEY `idx_sf_daa_point` (`point_id`, `del_flag`, `attachment_id`),
  KEY `idx_sf_daa_uploader` (`uploaded_by_id`, `del_flag`, `uploaded_time`),
  KEY `idx_sf_daa_uploaded` (`del_flag`, `uploaded_time`, `attachment_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='资料归档管理-归档附件';

-- ----------------------------
-- 菜单与按钮权限
-- ----------------------------

-- 若资料与知识管理目录不存在，则先创建。
SET @archive_parent_id := (
  SELECT `menu_id`
  FROM `sys_menu`
  WHERE `path` = 'knowledge-management'
    AND `menu_type` = 'M'
  LIMIT 1
);

SET @next_menu_id := (SELECT COALESCE(MAX(`menu_id`), 0) + 1 FROM `sys_menu`);

INSERT INTO `sys_menu` (
  `menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`,
  `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`,
  `create_by`, `create_time`, `update_by`, `update_time`, `remark`
)
SELECT
  @next_menu_id, '资料与知识管理', 0, 20, 'knowledge-management', '', '', 'KnowledgeManagement',
  1, 0, 'M', '0', '0', '', 'folder',
  'admin', SYSDATE(), '', NULL, '资料与知识管理目录'
WHERE @archive_parent_id IS NULL;

SET @archive_parent_id := (
  SELECT `menu_id`
  FROM `sys_menu`
  WHERE `path` = 'knowledge-management'
    AND `menu_type` = 'M'
  LIMIT 1
);

-- 页面菜单：资料归档管理。
SET @archive_menu_id := (
  SELECT `menu_id`
  FROM `sys_menu`
  WHERE `perms` = 'knowledgeBase:documentArchive:list'
     OR `component` = 'KnowledgeBase/DocumentArchive/index'
  LIMIT 1
);

SET @next_menu_id := (SELECT COALESCE(MAX(`menu_id`), 0) + 1 FROM `sys_menu`);

INSERT INTO `sys_menu` (
  `menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`,
  `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`,
  `create_by`, `create_time`, `update_by`, `update_time`, `remark`
)
SELECT
  @next_menu_id, '资料归档管理', @archive_parent_id, 2, 'document-archive', 'KnowledgeBase/DocumentArchive/index', '', 'DocumentArchive',
  1, 0, 'C', '0', '0', 'knowledgeBase:documentArchive:list', 'folder',
  'admin', SYSDATE(), '', NULL, '资料归档管理菜单'
WHERE @archive_parent_id IS NOT NULL
  AND @archive_menu_id IS NULL;

SET @archive_menu_id := (
  SELECT `menu_id`
  FROM `sys_menu`
  WHERE `perms` = 'knowledgeBase:documentArchive:list'
     OR `component` = 'KnowledgeBase/DocumentArchive/index'
  LIMIT 1
);

UPDATE `sys_menu`
SET
  `menu_name` = '资料归档管理',
  `parent_id` = @archive_parent_id,
  `order_num` = 2,
  `path` = 'document-archive',
  `component` = 'KnowledgeBase/DocumentArchive/index',
  `route_name` = 'DocumentArchive',
  `is_frame` = 1,
  `is_cache` = 0,
  `menu_type` = 'C',
  `visible` = '0',
  `status` = '0',
  `perms` = 'knowledgeBase:documentArchive:list',
  `icon` = 'folder',
  `update_by` = 'admin',
  `update_time` = SYSDATE(),
  `remark` = '资料归档管理菜单'
WHERE `menu_id` = @archive_menu_id
  AND @archive_parent_id IS NOT NULL;

-- 按钮权限：查询/新建/编辑/删除/导出清单/批量打包下载/上传附件。
SET @next_menu_id := (SELECT COALESCE(MAX(`menu_id`), 0) + 1 FROM `sys_menu`);
INSERT INTO `sys_menu` (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
SELECT @next_menu_id, '资料归档管理查询', @archive_menu_id, 1, '', '', '', '', 1, 0, 'F', '0', '0', 'knowledgeBase:documentArchive:query', '#', 'admin', SYSDATE(), '', NULL, ''
WHERE @archive_menu_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'knowledgeBase:documentArchive:query');

SET @next_menu_id := (SELECT COALESCE(MAX(`menu_id`), 0) + 1 FROM `sys_menu`);
INSERT INTO `sys_menu` (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
SELECT @next_menu_id, '资料归档管理新增', @archive_menu_id, 2, '', '', '', '', 1, 0, 'F', '0', '0', 'knowledgeBase:documentArchive:add', '#', 'admin', SYSDATE(), '', NULL, ''
WHERE @archive_menu_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'knowledgeBase:documentArchive:add');

SET @next_menu_id := (SELECT COALESCE(MAX(`menu_id`), 0) + 1 FROM `sys_menu`);
INSERT INTO `sys_menu` (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
SELECT @next_menu_id, '资料归档管理修改', @archive_menu_id, 3, '', '', '', '', 1, 0, 'F', '0', '0', 'knowledgeBase:documentArchive:edit', '#', 'admin', SYSDATE(), '', NULL, ''
WHERE @archive_menu_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'knowledgeBase:documentArchive:edit');

SET @next_menu_id := (SELECT COALESCE(MAX(`menu_id`), 0) + 1 FROM `sys_menu`);
INSERT INTO `sys_menu` (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
SELECT @next_menu_id, '资料归档管理删除', @archive_menu_id, 4, '', '', '', '', 1, 0, 'F', '0', '0', 'knowledgeBase:documentArchive:remove', '#', 'admin', SYSDATE(), '', NULL, ''
WHERE @archive_menu_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'knowledgeBase:documentArchive:remove');

SET @next_menu_id := (SELECT COALESCE(MAX(`menu_id`), 0) + 1 FROM `sys_menu`);
INSERT INTO `sys_menu` (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
SELECT @next_menu_id, '资料归档清单导出', @archive_menu_id, 5, '', '', '', '', 1, 0, 'F', '0', '0', 'knowledgeBase:documentArchive:export', '#', 'admin', SYSDATE(), '', NULL, ''
WHERE @archive_menu_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'knowledgeBase:documentArchive:export');

SET @next_menu_id := (SELECT COALESCE(MAX(`menu_id`), 0) + 1 FROM `sys_menu`);
INSERT INTO `sys_menu` (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
SELECT @next_menu_id, '资料包打包下载', @archive_menu_id, 6, '', '', '', '', 1, 0, 'F', '0', '0', 'knowledgeBase:documentArchive:download', '#', 'admin', SYSDATE(), '', NULL, ''
WHERE @archive_menu_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'knowledgeBase:documentArchive:download');

SET @next_menu_id := (SELECT COALESCE(MAX(`menu_id`), 0) + 1 FROM `sys_menu`);
INSERT INTO `sys_menu` (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
SELECT @next_menu_id, '资料归档附件上传', @archive_menu_id, 7, '', '', '', '', 1, 0, 'F', '0', '0', 'knowledgeBase:documentArchive:upload', '#', 'admin', SYSDATE(), '', NULL, ''
WHERE @archive_menu_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'knowledgeBase:documentArchive:upload');

UPDATE `sys_menu`
SET
  `parent_id` = @archive_menu_id,
  `menu_type` = 'F',
  `visible` = '0',
  `status` = '0',
  `icon` = '#',
  `update_by` = 'admin',
  `update_time` = SYSDATE(),
  `menu_name` = CASE `perms`
    WHEN 'knowledgeBase:documentArchive:query' THEN '资料归档管理查询'
    WHEN 'knowledgeBase:documentArchive:add' THEN '资料归档管理新增'
    WHEN 'knowledgeBase:documentArchive:edit' THEN '资料归档管理修改'
    WHEN 'knowledgeBase:documentArchive:remove' THEN '资料归档管理删除'
    WHEN 'knowledgeBase:documentArchive:export' THEN '资料归档清单导出'
    WHEN 'knowledgeBase:documentArchive:download' THEN '资料包打包下载'
    WHEN 'knowledgeBase:documentArchive:upload' THEN '资料归档附件上传'
    ELSE `menu_name`
  END,
  `order_num` = CASE `perms`
    WHEN 'knowledgeBase:documentArchive:query' THEN 1
    WHEN 'knowledgeBase:documentArchive:add' THEN 2
    WHEN 'knowledgeBase:documentArchive:edit' THEN 3
    WHEN 'knowledgeBase:documentArchive:remove' THEN 4
    WHEN 'knowledgeBase:documentArchive:export' THEN 5
    WHEN 'knowledgeBase:documentArchive:download' THEN 6
    WHEN 'knowledgeBase:documentArchive:upload' THEN 7
    ELSE `order_num`
  END
WHERE @archive_menu_id IS NOT NULL
  AND `perms` IN (
    'knowledgeBase:documentArchive:query',
    'knowledgeBase:documentArchive:add',
    'knowledgeBase:documentArchive:edit',
    'knowledgeBase:documentArchive:remove',
    'knowledgeBase:documentArchive:export',
    'knowledgeBase:documentArchive:download',
    'knowledgeBase:documentArchive:upload'
  );

-- 仅初始化超级管理员完整权限；其他角色后续在角色管理中手动授权。
SET @admin_role_id := (
  SELECT `role_id`
  FROM `sys_role`
  WHERE `role_key` = 'admin'
    AND `del_flag` = '0'
  ORDER BY `role_id`
  LIMIT 1
);

INSERT IGNORE INTO `sys_role_menu` (`role_id`, `menu_id`)
SELECT @admin_role_id, `menu_id`
FROM `sys_menu`
WHERE @admin_role_id IS NOT NULL
  AND (
    `menu_id` = @archive_parent_id
    OR `menu_id` = @archive_menu_id
    OR `perms` IN (
      'knowledgeBase:documentArchive:query',
      'knowledgeBase:documentArchive:add',
      'knowledgeBase:documentArchive:edit',
      'knowledgeBase:documentArchive:remove',
      'knowledgeBase:documentArchive:export',
      'knowledgeBase:documentArchive:download',
      'knowledgeBase:documentArchive:upload'
    )
  );

COMMIT;

-- ----------------------------
-- 部署核对查询
-- ----------------------------

-- 期望返回 3 张表。
SELECT `table_name`, `table_comment`
FROM `information_schema`.`tables`
WHERE `table_schema` = DATABASE()
  AND `table_name` IN (
    'sf_document_archive_package',
    'sf_document_archive_point',
    'sf_document_archive_attachment'
  )
ORDER BY `table_name`;

-- 期望返回 1 个页面菜单和 7 个按钮权限。
SELECT `menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `menu_type`, `perms`, `visible`, `status`
FROM `sys_menu`
WHERE `menu_id` = @archive_menu_id
   OR `parent_id` = @archive_menu_id
ORDER BY `menu_type`, `order_num`, `menu_id`;

SELECT
  SUM(CASE WHEN `menu_id` = @archive_menu_id AND `menu_type` = 'C' THEN 1 ELSE 0 END) AS `document_archive_page_count`,
  SUM(CASE WHEN `parent_id` = @archive_menu_id AND `menu_type` = 'F' THEN 1 ELSE 0 END) AS `document_archive_button_count`
FROM `sys_menu`
WHERE `menu_id` = @archive_menu_id
   OR `parent_id` = @archive_menu_id;

-- 核对唯一键与列表索引。
SELECT `table_name`, `index_name`, `seq_in_index`, `column_name`, `non_unique`
FROM `information_schema`.`statistics`
WHERE `table_schema` = DATABASE()
  AND `table_name` IN (
    'sf_document_archive_package',
    'sf_document_archive_point',
    'sf_document_archive_attachment'
  )
ORDER BY `table_name`, `index_name`, `seq_in_index`;

-- EXPLAIN 示例：列表检索应命中 idx_sf_dap_list 或 idx_sf_dap_created，本周汇总应命中 create_time 相关索引。
-- EXPLAIN SELECT * FROM sf_document_archive_package
-- WHERE del_flag = '0' AND project_type = 1 AND equipment_type = '蒸汽发生器'
--   AND create_time >= '2026-01-01 00:00:00'
-- ORDER BY create_time DESC, package_id DESC
-- LIMIT 10;

-- ----------------------------
-- 回滚边界（人工确认后执行，不自动删除业务表）
-- ----------------------------
-- DELETE FROM sys_role_menu WHERE menu_id IN (
--   SELECT menu_id FROM sys_menu
--   WHERE menu_id = @archive_menu_id
--      OR parent_id = @archive_menu_id
--      OR perms LIKE 'knowledgeBase:documentArchive:%'
-- );
-- DELETE FROM sys_menu
-- WHERE menu_id = @archive_menu_id
--    OR parent_id = @archive_menu_id
--    OR perms LIKE 'knowledgeBase:documentArchive:%';
-- 仅在确认无业务数据且已备份后，才可人工 DROP TABLE 三张资料归档业务表。
