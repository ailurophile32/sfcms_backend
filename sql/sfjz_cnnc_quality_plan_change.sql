-- ----------------------------
-- 中核质量计划变更单：业务表、菜单权限和流程配置
-- ----------------------------

CREATE TABLE IF NOT EXISTS `sf_cnnc_quality_plan_change` (
  `change_id` bigint NOT NULL AUTO_INCREMENT COMMENT '中核质量计划变更单ID',
  `source_plan_id` bigint NOT NULL COMMENT '来源核电质量计划ID',
  `change_no` varchar(100) NOT NULL COMMENT '变更单编号',
  `quality_plan_name` varchar(255) NOT NULL COMMENT '继承的质量计划名称快照',
  `quality_plan_no` varchar(100) NOT NULL COMMENT '继承的质量计划编号快照',
  `version` varchar(50) NOT NULL DEFAULT '' COMMENT '版本',
  `supplier_name` varchar(255) NOT NULL DEFAULT '' COMMENT '供应商名称',
  `qa_grade` varchar(50) NOT NULL DEFAULT '' COMMENT '质保等级',
  `spec_grade` varchar(50) NOT NULL DEFAULT '' COMMENT '规范等级',
  `contract_no` varchar(100) NOT NULL DEFAULT '' COMMENT '合同包号',
  `equipment_name` varchar(255) NOT NULL DEFAULT '' COMMENT '设备名称',
  `part_name` varchar(255) NOT NULL DEFAULT '' COMMENT '零部件名称',
  `reason_desc` longtext COMMENT '质量计划变更原因描述',
  `category_process` longtext COMMENT '工序序号和内容的变更说明',
  `category_standard` longtext COMMENT '适用标准/文件名称或编号的变更说明',
  `category_control_point` longtext COMMENT '质量控制点类型的变更说明',
  `sign_json` longtext COMMENT '编制/审核/批准/监造签字JSON',
  `status` tinyint unsigned NOT NULL DEFAULT 0 COMMENT '状态（0草稿 1待编审签旧流程 2待编制 3待审核 4待批准 5待监造确认 6已批准 7已关闭 8异常终止）',
  `stage` tinyint unsigned NOT NULL DEFAULT 1 COMMENT '阶段（1变更申请编制 2编审签确认旧流程 3编制确认 4审核确认 5批准确认 6监造确认 7完成）',
  `workflow_instance_id` bigint DEFAULT NULL COMMENT '通用流程实例ID',
  `form_json` longtext COMMENT '表单内容JSON',
  `attachment_json` longtext COMMENT '附件JSON',
  `del_flag` char(1) NOT NULL DEFAULT '0' COMMENT '删除标志（0代表存在 2代表删除）',
  `create_by` varchar(64) DEFAULT '' COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_by` varchar(64) DEFAULT '' COMMENT '更新者',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  `remark` varchar(500) DEFAULT NULL COMMENT '备注',
  PRIMARY KEY (`change_id`),
  UNIQUE KEY `uk_sf_cqpc_change_no` (`change_no`, `del_flag`),
  KEY `idx_sf_cqpc_list` (`del_flag`, `change_id`),
  KEY `idx_sf_cqpc_source` (`source_plan_id`, `del_flag`),
  KEY `idx_sf_cqpc_workflow` (`workflow_instance_id`, `del_flag`),
  KEY `idx_sf_cqpc_search` (`change_no`, `quality_plan_no`, `status`, `del_flag`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='中核质量计划变更单表';

ALTER TABLE `sf_cnnc_quality_plan_change`
  MODIFY `status` tinyint unsigned NOT NULL DEFAULT 0 COMMENT '状态（0草稿 1待编审签旧流程 2待编制 3待审核 4待批准 5待监造确认 6已批准 7已关闭 8异常终止）',
  MODIFY `stage` tinyint unsigned NOT NULL DEFAULT 1 COMMENT '阶段（1变更申请编制 2编审签确认旧流程 3编制确认 4审核确认 5批准确认 6监造确认 7完成）';

-- 只迁移旧四阶段业务表编码；已启动流程实例仍使用各自冻结的 config_snapshot。
UPDATE `sf_cnnc_quality_plan_change` c
LEFT JOIN `sys_workflow_instance` i ON i.instance_id = c.workflow_instance_id AND i.del_flag = '0'
SET c.`status` = CASE c.`status`
    WHEN 2 THEN 5
    WHEN 3 THEN 6
    WHEN 4 THEN 7
    WHEN 5 THEN 8
    ELSE c.`status`
  END
WHERE c.`status` IN (2, 3, 4, 5)
  AND c.`stage` <= 4
  AND (
    i.current_node_code IS NULL
    OR i.current_node_code NOT IN ('SUPPLIER_PREPARE', 'SUPPLIER_REVIEW', 'SUPPLIER_APPROVAL')
  );

UPDATE `sf_cnnc_quality_plan_change`
SET `stage` = CASE `stage`
    WHEN 3 THEN 6
    WHEN 4 THEN 7
    ELSE `stage`
  END
WHERE `stage` IN (3, 4) AND `status` IN (5, 6, 7, 8);

SET @cnnc_qpc_menu_id := 2046;
SET @plan_management_parent_id := (
  SELECT menu_id FROM `sys_menu`
  WHERE path = 'planManagement' OR perms = 'planManagement' OR menu_name = '计划管理'
  LIMIT 1
);
SET @plan_management_parent_id := IFNULL(@plan_management_parent_id, 0);

INSERT INTO `sys_menu` (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (@cnnc_qpc_menu_id, '中核质量计划变更单', @plan_management_parent_id, '6', 'cnnc-quality-plan-change', 'planManagement/cnncQualityPlanChange/index', '', '', 1, 0, 'C', '0', '0', 'planManagement:cnncQualityPlanChange:list', 'form', 'admin', sysdate(), '', NULL, '中核质量计划变更单业务菜单')
ON DUPLICATE KEY UPDATE menu_name = VALUES(menu_name), parent_id = VALUES(parent_id), order_num = VALUES(order_num), path = VALUES(path), component = VALUES(component), visible = VALUES(visible), status = VALUES(status), perms = VALUES(perms), icon = VALUES(icon), remark = VALUES(remark);
INSERT INTO `sys_menu` (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (2047, '中核质量计划变更单查询', @cnnc_qpc_menu_id, '1', '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:cnncQualityPlanChange:query', '#', 'admin', sysdate(), '', NULL, '')
ON DUPLICATE KEY UPDATE menu_name = VALUES(menu_name), parent_id = VALUES(parent_id), order_num = VALUES(order_num), perms = VALUES(perms), status = VALUES(status);
INSERT INTO `sys_menu` (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (2048, '中核质量计划变更单新增', @cnnc_qpc_menu_id, '2', '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:cnncQualityPlanChange:add', '#', 'admin', sysdate(), '', NULL, '')
ON DUPLICATE KEY UPDATE menu_name = VALUES(menu_name), parent_id = VALUES(parent_id), order_num = VALUES(order_num), perms = VALUES(perms), status = VALUES(status);
INSERT INTO `sys_menu` (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (2049, '中核质量计划变更单修改', @cnnc_qpc_menu_id, '3', '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:cnncQualityPlanChange:edit', '#', 'admin', sysdate(), '', NULL, '')
ON DUPLICATE KEY UPDATE menu_name = VALUES(menu_name), parent_id = VALUES(parent_id), order_num = VALUES(order_num), perms = VALUES(perms), status = VALUES(status);
INSERT INTO `sys_menu` (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (2050, '中核质量计划变更单删除', @cnnc_qpc_menu_id, '4', '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:cnncQualityPlanChange:remove', '#', 'admin', sysdate(), '', NULL, '')
ON DUPLICATE KEY UPDATE menu_name = VALUES(menu_name), parent_id = VALUES(parent_id), order_num = VALUES(order_num), perms = VALUES(perms), status = VALUES(status);
INSERT INTO `sys_menu` (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (2051, '中核质量计划变更单复制', @cnnc_qpc_menu_id, '5', '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:cnncQualityPlanChange:copy', '#', 'admin', sysdate(), '', NULL, '')
ON DUPLICATE KEY UPDATE menu_name = VALUES(menu_name), parent_id = VALUES(parent_id), order_num = VALUES(order_num), perms = VALUES(perms), status = VALUES(status);
INSERT INTO `sys_menu` (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES (2052, '中核质量计划变更单导出', @cnnc_qpc_menu_id, '6', '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:cnncQualityPlanChange:export', '#', 'admin', sysdate(), '', NULL, '')
ON DUPLICATE KEY UPDATE menu_name = VALUES(menu_name), parent_id = VALUES(parent_id), order_num = VALUES(order_num), perms = VALUES(perms), status = VALUES(status);

-- 给当前 HD 开头用户已有角色补菜单和按钮权限。
INSERT IGNORE INTO `sys_role_menu` (role_id, menu_id)
SELECT DISTINCT ur.role_id, m.menu_id
FROM sys_user u
JOIN sys_user_role ur ON ur.user_id = u.user_id
JOIN sys_menu m ON m.menu_id = @cnnc_qpc_menu_id OR m.parent_id = @cnnc_qpc_menu_id
WHERE u.del_flag = '0' AND u.user_name LIKE 'HD%';

-- 管理员已有菜单管理权限的角色也补新菜单，便于后台配置。
INSERT IGNORE INTO `sys_role_menu` (role_id, menu_id)
SELECT DISTINCT role_menu.role_id, m.menu_id
FROM `sys_role_menu` role_menu
JOIN `sys_menu` menu_permission ON menu_permission.menu_id = role_menu.menu_id
 AND menu_permission.perms = 'system:menu:list'
JOIN `sys_menu` m ON m.menu_id = @cnnc_qpc_menu_id OR m.parent_id = @cnnc_qpc_menu_id;

SET @wf_role_supervision_engineer := (SELECT role_id FROM sys_role WHERE role_key = 'workflow_supervision_engineer' AND del_flag = '0' ORDER BY role_id LIMIT 1);
SET @wf_role_quality_supervisor := (SELECT role_id FROM sys_role WHERE role_key = 'workflow_quality_supervisor' AND del_flag = '0' ORDER BY role_id LIMIT 1);
SET @wf_user_first_hd := (SELECT user_id FROM sys_user WHERE del_flag = '0' AND status = '0' AND active_flag = 'Y' AND user_name LIKE 'HD%' ORDER BY user_id LIMIT 1);
SET @wf_user_fallback := (SELECT user_id FROM sys_user WHERE del_flag = '0' AND status = '0' AND active_flag = 'Y' AND (user_name = 'wf_zhanggong' OR nick_name = '张工') ORDER BY user_id LIMIT 1);
SET @wf_user_operator := COALESCE(@wf_user_first_hd, @wf_user_fallback);
SET @wf_operator_name := (SELECT nick_name FROM sys_user WHERE user_id = @wf_user_operator);
SET @zhzlbgd_config_id := (SELECT config_id FROM sys_workflow_config WHERE flow_code = 'WF_ZHZLBGD' ORDER BY config_id LIMIT 1);
UPDATE sys_workflow_config
SET flow_code = 'WF_ZHZLBGD'
WHERE flow_code = 'WF_CNNC_QP_CHANGE' AND @zhzlbgd_config_id IS NULL;

INSERT INTO sys_workflow_config(flow_code, flow_name, form_type, form_key, version, manager_user_id, manager_user_name, status, config_json, config_fingerprint, del_flag, create_by, create_time, update_by, update_time, remark)
VALUES('WF_ZHZLBGD', '中核质量计划变更单流程', @cnnc_qpc_menu_id, 6, 'v1.1', NULL, '', 0,
CAST(JSON_OBJECT(
  'sections', JSON_ARRAY(
    JSON_OBJECT('key','change_apply','name','变更申请','required',true),
    JSON_OBJECT('key','supplier_prepare','name','编制确认','required',true),
    JSON_OBJECT('key','supplier_review','name','审核确认','required',true),
    JSON_OBJECT('key','supplier_approval','name','批准确认','required',true),
    JSON_OBJECT('key','supervision_confirm','name','监造确认','required',true)
  ),
  'nodes', JSON_ARRAY(
    JSON_OBJECT('nodeCode','CHANGE_DRAFT','signMode',0,'name','变更申请编制','type','填报','role','供应商质量人员','roleId',@wf_role_supervision_engineer,'operatorStrategy','role','operatorUserIds',JSON_ARRAY(@wf_user_operator),'sectionKeys',JSON_ARRAY('change_apply'),'actions',JSON_ARRAY('submit','withdraw','transfer','communicate','upload'),'allowReject',false,'submitButtonText','提交至编制确认','deadlineDays',0),
    JSON_OBJECT('nodeCode','SUPPLIER_PREPARE','signMode',0,'name','编制确认','type','审批','role','供应商编制','roleId',@wf_role_quality_supervisor,'operatorStrategy','role','operatorUserIds',JSON_ARRAY(@wf_user_operator),'sectionKeys',JSON_ARRAY('supplier_prepare'),'actions',JSON_ARRAY('approve','reject','transfer','communicate','cc'),'allowReject',true,'submitButtonText','提交至审核确认','deadlineDays',3),
    JSON_OBJECT('nodeCode','SUPPLIER_REVIEW','signMode',0,'name','审核确认','type','审批','role','供应商审核','roleId',@wf_role_quality_supervisor,'operatorStrategy','role','operatorUserIds',JSON_ARRAY(@wf_user_operator),'sectionKeys',JSON_ARRAY('supplier_review'),'actions',JSON_ARRAY('approve','reject','transfer','communicate','cc'),'allowReject',true,'submitButtonText','提交至批准确认','deadlineDays',3),
    JSON_OBJECT('nodeCode','SUPPLIER_APPROVAL','signMode',0,'name','批准确认','type','审批','role','供应商批准','roleId',@wf_role_quality_supervisor,'operatorStrategy','role','operatorUserIds',JSON_ARRAY(@wf_user_operator),'sectionKeys',JSON_ARRAY('supplier_approval'),'actions',JSON_ARRAY('approve','reject','transfer','communicate','cc'),'allowReject',true,'submitButtonText','提交至监造确认','deadlineDays',3),
    JSON_OBJECT('nodeCode','SUPERVISION_CONFIRM','signMode',0,'name','监造确认','type','审批','role','监造代表','roleId',@wf_role_supervision_engineer,'operatorStrategy','role','operatorUserIds',JSON_ARRAY(@wf_user_operator),'sectionKeys',JSON_ARRAY('supervision_confirm'),'actions',JSON_ARRAY('approve','reject','transfer','communicate','cc'),'allowReject',true,'submitButtonText','提交','deadlineDays',3),
    JSON_OBJECT('nodeCode','COMPLETED','name','完成','type','结束','role','系统','operatorStrategy','role','sectionKeys',JSON_ARRAY(),'actions',JSON_ARRAY(),'allowReject',false,'deadlineDays',0)
  ),
  'areaQualityMap', JSON_ARRAY()
) AS CHAR),
'v1.1:cnnc-quality-plan-change-split-sign', '0', 'admin', sysdate(), 'admin', sysdate(),
'变更申请编制 → 编制确认 → 审核确认 → 批准确认 → 监造确认 → 完成。')
ON DUPLICATE KEY UPDATE flow_name = VALUES(flow_name), form_type = VALUES(form_type), form_key = VALUES(form_key), version = VALUES(version), status = VALUES(status), config_json = VALUES(config_json), config_fingerprint = VALUES(config_fingerprint), update_by = VALUES(update_by), update_time = VALUES(update_time), remark = VALUES(remark);

-- 回滚 SQL
-- DELETE FROM sys_role_menu WHERE menu_id IN (2046, 2047, 2048, 2049, 2050, 2051, 2052);
-- DELETE FROM sys_menu WHERE menu_id IN (2046, 2047, 2048, 2049, 2050, 2051, 2052);
-- UPDATE sys_workflow_config SET del_flag = '2', status = 1 WHERE flow_code = 'WF_ZHZLBGD';
-- status/stage 迁移不做通用反推回滚，避免把新流程 3/4/5 编码误还原；需要回退时按上线前备份恢复业务表。
-- DROP TABLE IF EXISTS sf_cnnc_quality_plan_change;
