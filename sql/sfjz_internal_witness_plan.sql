-- 厂内见证计划：主表、菜单和按钮权限。

CREATE TABLE IF NOT EXISTS `sf_internal_witness_plan` (
  `plan_id` bigint NOT NULL AUTO_INCREMENT COMMENT '厂内见证计划ID',
  `source_type` tinyint unsigned NOT NULL DEFAULT 2 COMMENT '来源类型（0核电计划 1调度计划 2手工建点）',
  `source_plan_id` bigint DEFAULT NULL COMMENT '来源计划ID',
  `source_detail_id` bigint DEFAULT NULL COMMENT '来源明细ID，调度计划明细使用',
  `source_row_key` varchar(100) DEFAULT NULL COMMENT '核电质量计划JSON明细行标识',
  `template_id` bigint DEFAULT NULL COMMENT '见证点模板ID',
  `workflow_instance_id` bigint DEFAULT NULL COMMENT '通用流程实例ID',
  `active_key` char(64) DEFAULT NULL COMMENT '未删除数据唯一键，删除时置空',
  `job_no` varchar(100) NOT NULL DEFAULT '' COMMENT '工号',
  `project_name` varchar(100) NOT NULL DEFAULT '' COMMENT '项目',
  `plan_basis` tinyint unsigned NULL DEFAULT NULL COMMENT '签订情况（取监造协议agreement_status：0监造协议已签订 1监造协议待签订 2监造协议洽谈中 3无监造 4核电MQCP 5项目MPP由服务事业部负责 6预投工号事业部负责）',
  `component_name` varchar(100) NOT NULL DEFAULT '' COMMENT '部件名称',
  `plan_process_value` varchar(100) NOT NULL DEFAULT '' COMMENT '作业计划工序字典值',
  `plan_process_name` varchar(255) NOT NULL DEFAULT '' COMMENT '作业计划工序名称快照',
  `witness_point_value` varchar(100) NOT NULL DEFAULT '' COMMENT '见证点字典值',
  `witness_point_name` varchar(255) NOT NULL DEFAULT '' COMMENT '见证点名称快照',
  `witness_point_type` varchar(10) NOT NULL DEFAULT '' COMMENT '核电来源控制点串；广核两位，中核三位，空列用-占位',
  `planned_witness_date` date DEFAULT NULL COMMENT '计划见证日期',
  `notice_work_days` int NOT NULL DEFAULT 0 COMMENT '提前通知天数',
  `notice_date` date DEFAULT NULL COMMENT '提前通知日期',
  `owner_user_id` bigint DEFAULT NULL COMMENT '负责人用户ID',
  `owner_name` varchar(64) NOT NULL DEFAULT '' COMMENT '负责人姓名快照',
  `plan_status` tinyint unsigned NOT NULL DEFAULT 0 COMMENT '计划状态（0待下达 1已下达待确认 2待发通知单 3待执行 4执行中 5执行完毕 6已取消）',
  `witness_result` tinyint unsigned DEFAULT NULL COMMENT '见证状态（0未见证 1一次通过 2未通过）',
  `is_ab` tinyint unsigned NOT NULL DEFAULT 0 COMMENT '是否AB类（0否 1是）',
  `work_area_value` varchar(100) NOT NULL DEFAULT '' COMMENT '工区字典值',
  `work_area_name` varchar(100) NOT NULL DEFAULT '' COMMENT '工区名称快照',
  `match_offset` int NOT NULL DEFAULT 0 COMMENT '匹配修正天数',
  `online_flow_flag` tinyint unsigned NOT NULL DEFAULT 1 COMMENT '启动网上见证流程（0否 1是）',
  `responsible_area_json` text DEFAULT NULL COMMENT '责任工区/处室JSON',
  `reason` varchar(500) DEFAULT NULL COMMENT '原因',
  `serial_no` varchar(100) DEFAULT NULL COMMENT '关联信息：序号',
  `witness_notice_date` date DEFAULT NULL COMMENT '关联信息：见证通知日期',
  `ncr_no` varchar(100) DEFAULT NULL COMMENT 'NCR/关联单号',
  `linked_notice_no` varchar(255) DEFAULT NULL COMMENT '关联通知单',
  `linked_work_order_no` varchar(255) DEFAULT NULL COMMENT '关联工作联系单',
  `attachment_json` text DEFAULT NULL COMMENT '附件JSON',
  `match_status` tinyint unsigned NOT NULL DEFAULT 0 COMMENT '计划匹配状态（0未匹配 1已匹配 2手工建点）',
  `del_flag` varchar(20) NOT NULL DEFAULT '0' COMMENT '删除标记：0未删除，删除后写入本行自增主键值',
  `create_by` varchar(64) DEFAULT '' COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_by` varchar(64) DEFAULT '' COMMENT '更新者',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  `remark` varchar(500) DEFAULT NULL COMMENT '备注',
  PRIMARY KEY (`plan_id`),
  UNIQUE KEY `uk_sf_iwp_active_key` (`active_key`),
  KEY `idx_sf_iwp_list` (`del_flag`, `plan_status`, `source_type`, `planned_witness_date`, `plan_id`),
  KEY `idx_sf_iwp_job` (`del_flag`, `job_no`),
  KEY `idx_sf_iwp_owner` (`owner_user_id`, `del_flag`),
  KEY `idx_sf_iwp_workflow` (`workflow_instance_id`, `del_flag`),
  KEY `idx_sf_iwp_source` (`source_type`, `source_plan_id`, `source_detail_id`),
  KEY `idx_sf_iwp_template` (`template_id`),
  KEY `idx_sf_iwp_template_relation_value` (`del_flag`, `work_area_value`, `component_name`, `plan_process_value`, `witness_point_value`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='厂内见证计划';
-- Java/前端接口字段为 noticeDays，数据库保留历史物理列 notice_work_days，避免老库升级前列表不可用。
SET @sf_iwp_notice_days_sql := IF(
  EXISTS (SELECT 1 FROM information_schema.columns
          WHERE table_schema = DATABASE() AND table_name = 'sf_internal_witness_plan' AND column_name = 'notice_days')
  AND NOT EXISTS (SELECT 1 FROM information_schema.columns
          WHERE table_schema = DATABASE() AND table_name = 'sf_internal_witness_plan' AND column_name = 'notice_work_days'),
  'ALTER TABLE `sf_internal_witness_plan` CHANGE COLUMN `notice_days` `notice_work_days` int NOT NULL DEFAULT 0 COMMENT ''提前通知天数''',
  'SELECT 1'
);
PREPARE sf_iwp_notice_days_stmt FROM @sf_iwp_notice_days_sql;
EXECUTE sf_iwp_notice_days_stmt;
DEALLOCATE PREPARE sf_iwp_notice_days_stmt;

SET @sf_notice_notice_days_sql := IF(
  EXISTS (SELECT 1 FROM information_schema.columns
          WHERE table_schema = DATABASE() AND table_name = 'sf_witness_notice' AND column_name = 'notice_days')
  AND NOT EXISTS (SELECT 1 FROM information_schema.columns
          WHERE table_schema = DATABASE() AND table_name = 'sf_witness_notice' AND column_name = 'notice_work_days'),
  'ALTER TABLE `sf_witness_notice` CHANGE COLUMN `notice_days` `notice_work_days` int NOT NULL DEFAULT 0 COMMENT ''提前通知天数''',
  'SELECT 1'
);
PREPARE sf_notice_notice_days_stmt FROM @sf_notice_notice_days_sql;
EXECUTE sf_notice_notice_days_stmt;
DEALLOCATE PREPARE sf_notice_notice_days_stmt;
-- 列设置和表单字段默认值同步迁移到 noticeDays，避免历史偏好继续引用旧字段键。
SET @sf_column_default_notice_days_cleanup_sql := IF(
  EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'sys_table_column_default'),
  'DELETE old_col FROM sys_table_column_default old_col INNER JOIN sys_table_column_default new_col ON new_col.table_name = old_col.table_name AND new_col.column_key = ''noticeDays'' WHERE old_col.table_name IN (''plan-internal-witness-plan'', ''plan-supplier-witness-plan'') AND old_col.column_key = ''noticeWorkDays''',
  'SELECT 1'
);
PREPARE sf_column_default_notice_days_cleanup_stmt FROM @sf_column_default_notice_days_cleanup_sql;
EXECUTE sf_column_default_notice_days_cleanup_stmt;
DEALLOCATE PREPARE sf_column_default_notice_days_cleanup_stmt;

SET @sf_column_default_notice_days_update_sql := IF(
  EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'sys_table_column_default'),
  'UPDATE sys_table_column_default SET column_key = ''noticeDays'', update_by = ''migration'', update_time = NOW() WHERE table_name IN (''plan-internal-witness-plan'', ''plan-supplier-witness-plan'') AND column_key = ''noticeWorkDays''',
  'SELECT 1'
);
PREPARE sf_column_default_notice_days_update_stmt FROM @sf_column_default_notice_days_update_sql;
EXECUTE sf_column_default_notice_days_update_stmt;
DEALLOCATE PREPARE sf_column_default_notice_days_update_stmt;

SET @sf_user_column_notice_days_cleanup_sql := IF(
  EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'sys_user_table_column_preference'),
  'DELETE old_col FROM sys_user_table_column_preference old_col INNER JOIN sys_user_table_column_preference new_col ON new_col.user_id = old_col.user_id AND new_col.table_name = old_col.table_name AND new_col.column_key = ''noticeDays'' WHERE old_col.table_name IN (''plan-internal-witness-plan'', ''plan-supplier-witness-plan'') AND old_col.column_key = ''noticeWorkDays''',
  'SELECT 1'
);
PREPARE sf_user_column_notice_days_cleanup_stmt FROM @sf_user_column_notice_days_cleanup_sql;
EXECUTE sf_user_column_notice_days_cleanup_stmt;
DEALLOCATE PREPARE sf_user_column_notice_days_cleanup_stmt;

SET @sf_user_column_notice_days_update_sql := IF(
  EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'sys_user_table_column_preference'),
  'UPDATE sys_user_table_column_preference SET column_key = ''noticeDays'', update_by = ''migration'', update_time = NOW() WHERE table_name IN (''plan-internal-witness-plan'', ''plan-supplier-witness-plan'') AND column_key = ''noticeWorkDays''',
  'SELECT 1'
);
PREPARE sf_user_column_notice_days_update_stmt FROM @sf_user_column_notice_days_update_sql;
EXECUTE sf_user_column_notice_days_update_stmt;
DEALLOCATE PREPARE sf_user_column_notice_days_update_stmt;

SET @sf_form_default_notice_days_cleanup_sql := IF(
  EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'sys_table_form_field_default'),
  'DELETE old_col FROM sys_table_form_field_default old_col INNER JOIN sys_table_form_field_default new_col ON new_col.table_name = old_col.table_name AND new_col.column_key = ''noticeDays'' WHERE old_col.table_name IN (''plan-internal-witness-plan'', ''plan-supplier-witness-plan'') AND old_col.column_key = ''noticeWorkDays''',
  'SELECT 1'
);
PREPARE sf_form_default_notice_days_cleanup_stmt FROM @sf_form_default_notice_days_cleanup_sql;
EXECUTE sf_form_default_notice_days_cleanup_stmt;
DEALLOCATE PREPARE sf_form_default_notice_days_cleanup_stmt;

SET @sf_form_default_notice_days_update_sql := IF(
  EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'sys_table_form_field_default'),
  'UPDATE sys_table_form_field_default SET column_key = ''noticeDays'', update_by = ''migration'', update_time = NOW() WHERE table_name IN (''plan-internal-witness-plan'', ''plan-supplier-witness-plan'') AND column_key = ''noticeWorkDays''',
  'SELECT 1'
);
PREPARE sf_form_default_notice_days_update_stmt FROM @sf_form_default_notice_days_update_sql;
EXECUTE sf_form_default_notice_days_update_stmt;
DEALLOCATE PREPARE sf_form_default_notice_days_update_stmt;
SET @sf_column_default_notice_days_label_sql := IF(
  EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'sys_table_column_default' AND column_name = 'display_name'),
  'UPDATE sys_table_column_default SET display_name = ''提前通知天数'', update_by = ''migration'', update_time = NOW() WHERE table_name IN (''plan-internal-witness-plan'', ''plan-supplier-witness-plan'') AND column_key = ''noticeDays'' AND (display_name IS NULL OR display_name = '''' OR display_name = ''提前通知工作日'')',
  'SELECT 1'
);
PREPARE sf_column_default_notice_days_label_stmt FROM @sf_column_default_notice_days_label_sql;
EXECUTE sf_column_default_notice_days_label_stmt;
DEALLOCATE PREPARE sf_column_default_notice_days_label_stmt;
-- 补齐原型新增开关字段注释，保持既有列不新增业务字段。
ALTER TABLE `sf_internal_witness_plan`
  MODIFY COLUMN `is_ab` tinyint unsigned NOT NULL DEFAULT 0 COMMENT '是否AB类（0否 1是）',
  MODIFY COLUMN `online_flow_flag` tinyint unsigned NOT NULL DEFAULT 1 COMMENT '启动网上见证流程（0否 1是）';

-- 模板级联查询按状态、工区、部件、工序过滤；索引缺失时幂等补建。
SET @sf_wpt_selector_index_exists := (
  SELECT COUNT(1)
  FROM information_schema.statistics
  WHERE table_schema = DATABASE()
    AND table_name = 'sf_witness_point_template'
    AND index_name = 'idx_sf_wpt_selector'
);
SET @sf_wpt_table_exists := (
  SELECT COUNT(1)
  FROM information_schema.tables
  WHERE table_schema = DATABASE()
    AND table_name = 'sf_witness_point_template'
);
SET @sf_wpt_selector_index_sql := IF(
  @sf_wpt_table_exists > 0 AND @sf_wpt_selector_index_exists = 0,
  'ALTER TABLE `sf_witness_point_template` ADD INDEX `idx_sf_wpt_selector` (`work_area_value`, `component_name`, `plan_process_value`, `template_id`)',
  'SELECT 1'
);
PREPARE sf_wpt_selector_index_stmt FROM @sf_wpt_selector_index_sql;
EXECUTE sf_wpt_selector_index_stmt;
DEALLOCATE PREPARE sf_wpt_selector_index_stmt;

SET @internal_witness_menu_id := 158;

-- 新建页普通下拉的数据源由业务字典提供，避免在前端硬编码原型选项。
INSERT INTO `sf_dict_type`(`menu_id`, `dict_name`, `dict_type`, `status`, `create_by`, `create_time`, `remark`)
SELECT @internal_witness_menu_id, '厂内见证计划依据类型', 'internal_witness_plan_basis', '0', 'admin', SYSDATE(), '厂内见证计划新建页计划依据类型'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_type` WHERE `dict_type` = 'internal_witness_plan_basis');
SET @internal_witness_plan_basis_dict_id := (
  SELECT `dict_id` FROM `sf_dict_type` WHERE `dict_type` = 'internal_witness_plan_basis' LIMIT 1
);
INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `list_class`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @internal_witness_plan_basis_dict_id, 1, '监造协议已签订', '0', 'success', 0, '0', 'admin', SYSDATE(), '厂内见证计划依据类型'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE `dict_id` = @internal_witness_plan_basis_dict_id AND `dict_value` = '0');
INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `list_class`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @internal_witness_plan_basis_dict_id, 2, '监造协议待签订', '1', 'warning', 0, '0', 'admin', SYSDATE(), '厂内见证计划依据类型'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE `dict_id` = @internal_witness_plan_basis_dict_id AND `dict_value` = '1');
INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `list_class`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @internal_witness_plan_basis_dict_id, 3, '监造协议洽谈中', '2', 'warning', 0, '0', 'admin', SYSDATE(), '厂内见证计划依据类型'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE `dict_id` = @internal_witness_plan_basis_dict_id AND `dict_value` = '2');
INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `list_class`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @internal_witness_plan_basis_dict_id, 4, '无监造', '3', 'default', 0, '0', 'admin', SYSDATE(), '厂内见证计划依据类型'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE `dict_id` = @internal_witness_plan_basis_dict_id AND `dict_value` = '3');
INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `list_class`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @internal_witness_plan_basis_dict_id, 5, '核电MQCP', '4', 'processing', 0, '0', 'admin', SYSDATE(), '厂内见证计划依据类型'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE `dict_id` = @internal_witness_plan_basis_dict_id AND `dict_value` = '4');
INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `list_class`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @internal_witness_plan_basis_dict_id, 6, '项目MPP，由服务事业部负责', '5', 'processing', 0, '0', 'admin', SYSDATE(), '厂内见证计划依据类型'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE `dict_id` = @internal_witness_plan_basis_dict_id AND `dict_value` = '5');
INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `list_class`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @internal_witness_plan_basis_dict_id, 7, '预投工号，事业部负责', '6', 'processing', 0, '0', 'admin', SYSDATE(), '厂内见证计划依据类型'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE `dict_id` = @internal_witness_plan_basis_dict_id AND `dict_value` = '6');

INSERT INTO `sf_dict_type`(`menu_id`, `dict_name`, `dict_type`, `status`, `create_by`, `create_time`, `remark`)
SELECT @internal_witness_menu_id, '厂内见证状态', 'internal_witness_result', '0', 'admin', SYSDATE(), '厂内见证计划新建页见证状态'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_type` WHERE `dict_type` = 'internal_witness_result');
SET @internal_witness_result_dict_id := (
  SELECT `dict_id` FROM `sf_dict_type` WHERE `dict_type` = 'internal_witness_result' LIMIT 1
);
INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @internal_witness_result_dict_id, 1, '一次通过', '1', 0, '0', 'admin', SYSDATE(), '厂内见证状态'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE `dict_id` = @internal_witness_result_dict_id AND `dict_value` = '1');
INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @internal_witness_result_dict_id, 2, '非一次通过', '2', 0, '0', 'admin', SYSDATE(), '厂内见证状态'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE `dict_id` = @internal_witness_result_dict_id AND `dict_value` = '2');
INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @internal_witness_result_dict_id, 3, '不通过整改中', '3', 0, '0', 'admin', SYSDATE(), '厂内见证状态'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE `dict_id` = @internal_witness_result_dict_id AND `dict_value` = '3');
INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @internal_witness_result_dict_id, 4, '越点', '4', 0, '0', 'admin', SYSDATE(), '厂内见证状态'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE `dict_id` = @internal_witness_result_dict_id AND `dict_value` = '4');

INSERT INTO `sf_dict_ref` (`dict_id`, `menu_id`, `create_by`, `create_time`)
SELECT @internal_witness_plan_basis_dict_id, @internal_witness_menu_id, 'admin', SYSDATE()
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_ref` WHERE `dict_id` = @internal_witness_plan_basis_dict_id AND `menu_id` = @internal_witness_menu_id);
INSERT INTO `sf_dict_ref` (`dict_id`, `menu_id`, `create_by`, `create_time`)
SELECT @internal_witness_result_dict_id, @internal_witness_menu_id, 'admin', SYSDATE()
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_ref` WHERE `dict_id` = @internal_witness_result_dict_id AND `menu_id` = @internal_witness_menu_id);

UPDATE `sys_menu`
SET `menu_name` = '厂内见证计划',
    `parent_id` = 0,
    `order_num` = 6,
    `path` = 'internal-witness-plan',
    `component` = 'planManagement/internalWitnessPlan/index',
    `is_frame` = 1,
    `is_cache` = 0,
    `menu_type` = 'C',
    `visible` = '0',
    `status` = '0',
    `perms` = 'planManagement:internalWitnessPlan:list',
    `icon` = 'eye',
    `update_by` = 'admin',
    `update_time` = SYSDATE(),
    `remark` = '厂内见证计划业务菜单'
WHERE `menu_id` = @internal_witness_menu_id;

INSERT INTO `sys_menu`
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
SELECT 208, '厂内见证计划查询', @internal_witness_menu_id, 1, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:internalWitnessPlan:query', '#', 'admin', SYSDATE(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'planManagement:internalWitnessPlan:query');
INSERT INTO `sys_menu`
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
SELECT 209, '厂内见证计划新增', @internal_witness_menu_id, 2, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:internalWitnessPlan:add', '#', 'admin', SYSDATE(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'planManagement:internalWitnessPlan:add');
INSERT INTO `sys_menu`
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
SELECT 210, '厂内见证计划修改', @internal_witness_menu_id, 3, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:internalWitnessPlan:edit', '#', 'admin', SYSDATE(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'planManagement:internalWitnessPlan:edit');
INSERT INTO `sys_menu`
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
SELECT 211, '厂内见证计划删除', @internal_witness_menu_id, 4, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:internalWitnessPlan:remove', '#', 'admin', SYSDATE(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'planManagement:internalWitnessPlan:remove');
INSERT INTO `sys_menu`
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
SELECT 212, '厂内见证计划导出', @internal_witness_menu_id, 5, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:internalWitnessPlan:export', '#', 'admin', SYSDATE(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'planManagement:internalWitnessPlan:export');
INSERT INTO `sys_menu`
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
SELECT 213, '厂内见证计划下达', @internal_witness_menu_id, 6, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:internalWitnessPlan:issue', '#', 'admin', SYSDATE(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'planManagement:internalWitnessPlan:issue');
INSERT INTO `sys_menu`
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
SELECT 214, '厂内见证计划确认', @internal_witness_menu_id, 7, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:internalWitnessPlan:confirm', '#', 'admin', SYSDATE(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'planManagement:internalWitnessPlan:confirm');
INSERT INTO `sys_menu`
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
SELECT 220, '厂内见证计划退回', @internal_witness_menu_id, 8, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:internalWitnessPlan:reject', '#', 'admin', SYSDATE(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'planManagement:internalWitnessPlan:reject');
INSERT INTO `sys_menu`
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
SELECT 215, '厂内见证计划撤回', @internal_witness_menu_id, 9, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:internalWitnessPlan:withdraw', '#', 'admin', SYSDATE(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'planManagement:internalWitnessPlan:withdraw');
INSERT INTO `sys_menu`
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
SELECT 216, '厂内见证计划附件', @internal_witness_menu_id, 10, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:internalWitnessPlan:attachment', '#', 'admin', SYSDATE(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'planManagement:internalWitnessPlan:attachment');
INSERT INTO `sys_menu`
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
SELECT 217, '反存到见证点模板', @internal_witness_menu_id, 11, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:internalWitnessPlan:backTemplate', '#', 'admin', SYSDATE(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'planManagement:internalWitnessPlan:backTemplate');
INSERT INTO `sys_menu`
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
SELECT 218, '从核电质量计划选取', @internal_witness_menu_id, 12, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:internalWitnessPlan:createFromNuclear', '#', 'admin', SYSDATE(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'planManagement:internalWitnessPlan:createFromNuclear');
INSERT INTO `sys_menu`
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
SELECT 219, '从调度计划选取', @internal_witness_menu_id, 13, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:internalWitnessPlan:createFromDispatch', '#', 'admin', SYSDATE(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'planManagement:internalWitnessPlan:createFromDispatch');

INSERT IGNORE INTO `sys_role_menu` (`role_id`, `menu_id`)
SELECT DISTINCT rm.`role_id`, m.`menu_id`
FROM `sys_role_menu` rm
JOIN `sys_menu` granted ON granted.`menu_id` = rm.`menu_id`
JOIN `sys_menu` m ON m.`menu_id` = @internal_witness_menu_id OR m.`parent_id` = @internal_witness_menu_id
WHERE granted.`menu_id` = 1
   OR granted.`perms` IN ('planManagement:internalWitnessPlan:list', 'planManagement:productionSchedule:list', 'planManagement:nuclearQualityPlan:list');

-- Rollback:
-- DELETE rm FROM `sys_role_menu` rm JOIN `sys_menu` m ON rm.`menu_id` = m.`menu_id` WHERE m.`parent_id` = 158 OR m.`menu_id` = 158;
-- DELETE FROM `sys_menu` WHERE `parent_id` = 158 AND `perms` LIKE 'planManagement:internalWitnessPlan:%';
-- UPDATE `sys_menu` SET `component` = 'system/WorkflowConfig/index', `perms` = '', `visible` = '1', `icon` = 'form', `remark` = '工作流关联业务菜单' WHERE `menu_id` = 158;
-- DROP TABLE IF EXISTS `sf_internal_witness_plan`;
