-- 工作联系单一期：厂内联系单草稿最小链路。
-- 约束：联系单状态由流程实例推导，本表不维护独立状态字段。

CREATE TABLE IF NOT EXISTS `sf_work_contact` (
  `contact_id` bigint NOT NULL AUTO_INCREMENT COMMENT '工作联系单ID',
  `contact_no` varchar(100) NOT NULL COMMENT '工作联系单编号',
  `contact_scope` tinyint unsigned NOT NULL COMMENT '联系单范围（0供方 1厂内）',
  `job_no` varchar(100) NOT NULL COMMENT '项目工号',
  `project_name` varchar(200) NOT NULL COMMENT '项目名称快照',
  `internal_plan_id` bigint DEFAULT NULL COMMENT '关联厂内见证计划ID',
  `subject` varchar(255) NOT NULL COMMENT '主题',
  `problem_category` tinyint unsigned NOT NULL COMMENT '问题分类（0质量 1技术 2管理 3其他）',
  `involves_factory_ncr` tinyint unsigned NOT NULL DEFAULT 0 COMMENT '是否涉及厂内NCR（0否 1是）',
  `factory_ncr_no` varchar(100) DEFAULT NULL COMMENT '厂内NCR编号',
  `involved_dept_json` text COMMENT '涉及事业部快照JSON（部门ID和名称）',
  `supervision_opinion` text NOT NULL COMMENT '监造意见',
  `feedback_attachment_json` text COMMENT '反馈附件元数据JSON',
  `del_flag` varchar(20) NOT NULL DEFAULT '0' COMMENT '删除标记：0未删除，删除后写入本行自增主键值',
  `revision` int unsigned NOT NULL DEFAULT 0 COMMENT '乐观并发版本号',
  `remark` varchar(500) DEFAULT NULL COMMENT '备注',
  `create_by` varchar(64) DEFAULT '' COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_by` varchar(64) DEFAULT '' COMMENT '更新者',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`contact_id`),
  UNIQUE KEY `uk_sf_work_contact_no` (`contact_no`, `del_flag`),
  KEY `idx_sf_work_contact_list` (`del_flag`, `contact_id`),
  KEY `idx_sf_work_contact_project` (`del_flag`, `contact_scope`, `job_no`, `project_name`),
  KEY `idx_sf_work_contact_internal_plan` (`internal_plan_id`, `del_flag`, `contact_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='工作联系单';

-- 工作联系单菜单由流程配置占位页切换为业务页。
SET @work_contact_menu_id := (SELECT `menu_id` FROM `sys_menu` WHERE `perms` = 'workContact:internalContact:list' OR `component` = 'workContact/index' OR (`menu_name` = '?????' AND `path` = 'work-contact') ORDER BY CASE WHEN `perms` = 'workContact:internalContact:list' OR `component` = 'workContact/index' THEN 0 ELSE 1 END, `menu_id` DESC LIMIT 1);

UPDATE `sys_menu`
SET `menu_name` = '工作联系单',
    `parent_id` = 0,
    `order_num` = 13,
    `path` = 'work-contact',
    `component` = 'workContact/index',
    `query` = '',
    `route_name` = '',
    `is_frame` = 1,
    `is_cache` = 0,
    `menu_type` = 'C',
    `visible` = '0',
    `status` = '0',
    `perms` = 'workContact:internalContact:list',
    `icon` = 'form',
    `update_by` = 'admin',
    `update_time` = sysdate(),
    `remark` = '工作联系单菜单'
WHERE `menu_id` = @work_contact_menu_id;

INSERT INTO `sys_menu` (
  `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`,
  `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`
)
SELECT '工作联系单查询', @work_contact_menu_id, 1, '#', '', '', '', 1, 0,
       'F', '0', '0', 'workContact:internalContact:query', '#', 'admin', sysdate(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'workContact:internalContact:query');

INSERT INTO `sys_menu` (
  `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`,
  `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`
)
SELECT '工作联系单新增', @work_contact_menu_id, 2, '#', '', '', '', 1, 0,
       'F', '0', '0', 'workContact:internalContact:add', '#', 'admin', sysdate(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'workContact:internalContact:add');

INSERT INTO `sys_menu` (
  `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`,
  `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`
)
SELECT '工作联系单修改', @work_contact_menu_id, 3, '#', '', '', '', 1, 0,
       'F', '0', '0', 'workContact:internalContact:edit', '#', 'admin', sysdate(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'workContact:internalContact:edit');

-- 查询、新增、修改按钮权限由角色管理显式分配，脚本不自动扩张写权限。
