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
  `plan_basis` varchar(50) NOT NULL DEFAULT '' COMMENT '计划依据类型，如ITP',
  `component_name` varchar(255) NOT NULL DEFAULT '' COMMENT '部件名称',
  `process_name` varchar(255) NOT NULL DEFAULT '' COMMENT '工序',
  `witness_point_code` varchar(100) DEFAULT NULL COMMENT '见证点字典值',
  `witness_point_name` varchar(500) NOT NULL DEFAULT '' COMMENT '见证点展示文本',
  `planned_witness_date` date DEFAULT NULL COMMENT '计划见证日期',
  `notice_work_days` int NOT NULL DEFAULT 0 COMMENT '提前通知工作日',
  `notice_date` date DEFAULT NULL COMMENT '提前通知时间',
  `owner_user_id` bigint DEFAULT NULL COMMENT '负责人用户ID',
  `owner_name` varchar(64) NOT NULL DEFAULT '' COMMENT '负责人姓名快照',
  `plan_status` tinyint unsigned NOT NULL DEFAULT 0 COMMENT '计划状态（0待下达 1已下达待确认 2待发通知单 3已完成 4已撤回）',
  `witness_result` tinyint unsigned DEFAULT NULL COMMENT '见证状态（0未见证 1一次通过 2未通过）',
  `is_ab` tinyint unsigned NOT NULL DEFAULT 0 COMMENT '是否AB类（0否 1是）',
  `work_area` varchar(100) NOT NULL DEFAULT '' COMMENT '工区字典值',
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
  `del_flag` char(1) NOT NULL DEFAULT '0' COMMENT '删除标志（0存在 2删除）',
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
  KEY `idx_sf_iwp_template` (`template_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='厂内见证计划';

SET @internal_witness_menu_id := 2015;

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
SELECT 20151, '厂内见证计划查询', @internal_witness_menu_id, 1, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:internalWitnessPlan:query', '#', 'admin', SYSDATE(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'planManagement:internalWitnessPlan:query');
INSERT INTO `sys_menu`
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
SELECT 20152, '厂内见证计划新增', @internal_witness_menu_id, 2, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:internalWitnessPlan:add', '#', 'admin', SYSDATE(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'planManagement:internalWitnessPlan:add');
INSERT INTO `sys_menu`
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
SELECT 20153, '厂内见证计划修改', @internal_witness_menu_id, 3, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:internalWitnessPlan:edit', '#', 'admin', SYSDATE(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'planManagement:internalWitnessPlan:edit');
INSERT INTO `sys_menu`
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
SELECT 20154, '厂内见证计划删除', @internal_witness_menu_id, 4, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:internalWitnessPlan:remove', '#', 'admin', SYSDATE(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'planManagement:internalWitnessPlan:remove');
INSERT INTO `sys_menu`
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
SELECT 20155, '厂内见证计划导出', @internal_witness_menu_id, 5, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:internalWitnessPlan:export', '#', 'admin', SYSDATE(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'planManagement:internalWitnessPlan:export');
INSERT INTO `sys_menu`
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
SELECT 20156, '厂内见证计划下达', @internal_witness_menu_id, 6, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:internalWitnessPlan:issue', '#', 'admin', SYSDATE(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'planManagement:internalWitnessPlan:issue');
INSERT INTO `sys_menu`
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
SELECT 20157, '厂内见证计划确认', @internal_witness_menu_id, 7, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:internalWitnessPlan:confirm', '#', 'admin', SYSDATE(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'planManagement:internalWitnessPlan:confirm');
INSERT INTO `sys_menu`
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
SELECT 20163, '厂内见证计划退回', @internal_witness_menu_id, 8, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:internalWitnessPlan:reject', '#', 'admin', SYSDATE(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'planManagement:internalWitnessPlan:reject');
INSERT INTO `sys_menu`
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
SELECT 20158, '厂内见证计划撤回', @internal_witness_menu_id, 9, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:internalWitnessPlan:withdraw', '#', 'admin', SYSDATE(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'planManagement:internalWitnessPlan:withdraw');
INSERT INTO `sys_menu`
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
SELECT 20159, '厂内见证计划附件', @internal_witness_menu_id, 10, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:internalWitnessPlan:attachment', '#', 'admin', SYSDATE(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'planManagement:internalWitnessPlan:attachment');
INSERT INTO `sys_menu`
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
SELECT 20160, '反存到见证点模板', @internal_witness_menu_id, 11, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:internalWitnessPlan:backTemplate', '#', 'admin', SYSDATE(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'planManagement:internalWitnessPlan:backTemplate');
INSERT INTO `sys_menu`
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
SELECT 20161, '从核电质量计划选取', @internal_witness_menu_id, 12, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:internalWitnessPlan:createFromNuclear', '#', 'admin', SYSDATE(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'planManagement:internalWitnessPlan:createFromNuclear');
INSERT INTO `sys_menu`
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
SELECT 20162, '从调度计划选取', @internal_witness_menu_id, 13, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:internalWitnessPlan:createFromDispatch', '#', 'admin', SYSDATE(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'planManagement:internalWitnessPlan:createFromDispatch');

INSERT IGNORE INTO `sys_role_menu` (`role_id`, `menu_id`)
SELECT DISTINCT rm.`role_id`, m.`menu_id`
FROM `sys_role_menu` rm
JOIN `sys_menu` granted ON granted.`menu_id` = rm.`menu_id`
JOIN `sys_menu` m ON m.`menu_id` = @internal_witness_menu_id OR m.`parent_id` = @internal_witness_menu_id
WHERE granted.`menu_id` = 1
   OR granted.`perms` IN ('planManagement:internalWitnessPlan:list', 'planManagement:productionSchedule:list', 'planManagement:nuclearQualityPlan:list');

-- Rollback:
-- DELETE rm FROM `sys_role_menu` rm JOIN `sys_menu` m ON rm.`menu_id` = m.`menu_id` WHERE m.`parent_id` = 2015 OR m.`menu_id` = 2015;
-- DELETE FROM `sys_menu` WHERE `parent_id` = 2015 AND `perms` LIKE 'planManagement:internalWitnessPlan:%';
-- UPDATE `sys_menu` SET `component` = 'system/WorkflowConfig/index', `perms` = '', `visible` = '1', `icon` = 'form', `remark` = '工作流关联业务菜单' WHERE `menu_id` = 2015;
-- DROP TABLE IF EXISTS `sf_internal_witness_plan`;
