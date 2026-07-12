-- ----------------------------
-- 监造协议台账表、菜单权限和业务字典
-- 说明：按原型左侧导航一级菜单“监造协议台账”建设协议台账维护能力。
-- 约束：厂内工号及容量是唯一识别口径，导入时按该字段更新或新增。
-- 执行前：如 2010-2017 菜单ID已被其他模块占用，请先调整本脚本菜单ID。
-- ----------------------------

CREATE TABLE IF NOT EXISTS `sf_supervision_agreement` (
  `agreement_id` bigint NOT NULL AUTO_INCREMENT COMMENT '监造协议台账ID',
  `factory_job_no_capacity` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '厂内工号及容量',
  `schedule_p1` date NULL DEFAULT NULL COMMENT '排产情况（P1）',
  `project_name` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '项目名称',
  `agreement_status` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '' COMMENT '监造协议/ITP/MQCP签订情况',
  `supervisor_party` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '' COMMENT '监理方',
  `supervisors` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '' COMMENT '监理，多人用/分隔',
  `decompose_status` char(1) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '0' COMMENT '见证计划分解情况：0未分解 1部分分解 2已分解',
  `owner_names` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '' COMMENT '负责人，多人用/分隔',
  `has_ab_witness` char(1) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT 'N' COMMENT '是否含A、B类见证点：Y是 N否',
  `internal_witness_count` int NULL DEFAULT NULL COMMENT '厂内见证点数（不含R点）',
  `supplier_witness_count` int NULL DEFAULT NULL COMMENT '供方见证点数',
  `focus_content` varchar(1000) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '' COMMENT '需重点关注内容',
  `attachment_json` text CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL COMMENT '协议附件或来源文件元数据JSON',
  `source_file_name` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '' COMMENT '来源文件名称',
  `remind_status` char(1) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '0' COMMENT '提醒状态：0未提醒 1已提醒 2已处理',
  `del_flag` char(1) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '0' COMMENT '删除标志（0代表存在 2代表删除）',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '备注',
  `create_by` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '' COMMENT '创建者',
  `create_time` datetime NULL DEFAULT NULL COMMENT '创建时间',
  `update_by` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '' COMMENT '更新者',
  `update_time` datetime NULL DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`agreement_id`) USING BTREE,
  UNIQUE INDEX `uk_sf_sa_job_no_capacity`(`factory_job_no_capacity` ASC) USING BTREE COMMENT '台账唯一识别口径',
  INDEX `idx_sf_sa_project_name`(`project_name` ASC) USING BTREE,
  INDEX `idx_sf_sa_agreement_status`(`agreement_status` ASC) USING BTREE,
  INDEX `idx_sf_sa_supervisor_party`(`supervisor_party` ASC) USING BTREE,
  INDEX `idx_sf_sa_del_flag`(`del_flag` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 1 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '监造协议台账' ROW_FORMAT = Dynamic;

-- ----------------------------
-- 菜单权限：一级菜单 / 监造协议台账
-- ----------------------------
SET @supervision_agreement_menu_id := (
  SELECT menu_id FROM `sys_menu`
  WHERE menu_type = 'C' AND perms = 'basicSettings:supervisionAgreement:list'
  LIMIT 1
);
INSERT INTO `sys_menu`
SELECT 2010, '监造协议台账', 0, 4, 'supervision-agreement', 'basicSettings/supervisionAgreement/index', '', '', 1, 1, 'C', '0', '0', 'basicSettings:supervisionAgreement:list', 'profile', 'admin', sysdate(), '', NULL, '监造协议台账菜单'
WHERE @supervision_agreement_menu_id IS NULL;
SET @supervision_agreement_menu_id := COALESCE(@supervision_agreement_menu_id, 2010);

UPDATE `sys_menu`
SET `menu_name` = '监造协议台账',
    `parent_id` = 0,
    `order_num` = 4,
    `path` = 'supervision-agreement',
    `component` = 'basicSettings/supervisionAgreement/index',
    `menu_type` = 'C',
    `visible` = '0',
    `status` = '0',
    `perms` = 'basicSettings:supervisionAgreement:list',
    `icon` = 'profile',
    `update_by` = 'admin',
    `update_time` = sysdate()
WHERE `menu_id` = @supervision_agreement_menu_id;

INSERT INTO `sys_menu`
SELECT 2033, '监造协议台账查询', @supervision_agreement_menu_id, 1, '#', '', '', '', 1, 0, 'F', '0', '0', 'basicSettings:supervisionAgreement:query', '#', 'admin', sysdate(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE perms = 'basicSettings:supervisionAgreement:query');
INSERT INTO `sys_menu`
SELECT 2034, '监造协议台账新增', @supervision_agreement_menu_id, 2, '#', '', '', '', 1, 0, 'F', '0', '0', 'basicSettings:supervisionAgreement:add', '#', 'admin', sysdate(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE perms = 'basicSettings:supervisionAgreement:add');
INSERT INTO `sys_menu`
SELECT 2035, '监造协议台账修改', @supervision_agreement_menu_id, 3, '#', '', '', '', 1, 0, 'F', '0', '0', 'basicSettings:supervisionAgreement:edit', '#', 'admin', sysdate(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE perms = 'basicSettings:supervisionAgreement:edit');
INSERT INTO `sys_menu`
SELECT 2036, '监造协议台账删除', @supervision_agreement_menu_id, 4, '#', '', '', '', 1, 0, 'F', '0', '0', 'basicSettings:supervisionAgreement:remove', '#', 'admin', sysdate(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE perms = 'basicSettings:supervisionAgreement:remove');
INSERT INTO `sys_menu`
SELECT 2037, '监造协议台账导入', @supervision_agreement_menu_id, 5, '#', '', '', '', 1, 0, 'F', '0', '0', 'basicSettings:supervisionAgreement:import', '#', 'admin', sysdate(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE perms = 'basicSettings:supervisionAgreement:import');
INSERT INTO `sys_menu`
SELECT 2038, '监造协议台账导出', @supervision_agreement_menu_id, 6, '#', '', '', '', 1, 0, 'F', '0', '0', 'basicSettings:supervisionAgreement:export', '#', 'admin', sysdate(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE perms = 'basicSettings:supervisionAgreement:export');

-- ----------------------------
-- 业务字典：签订情况、监理方、分解情况
-- ----------------------------
INSERT INTO `sf_dict_type`(`menu_id`, `dict_name`, `dict_type`, `status`, `create_by`, `create_time`, `remark`)
SELECT @supervision_agreement_menu_id, '签订情况', 'agreement_status', '0', 'admin', sysdate(), '监造协议台账'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_type` WHERE menu_id = @supervision_agreement_menu_id AND dict_type = 'agreement_status');
SET @agreement_status_dict_id := (
  SELECT dict_id FROM `sf_dict_type`
  WHERE menu_id = @supervision_agreement_menu_id AND dict_type = 'agreement_status'
  LIMIT 1
);

INSERT INTO `sf_dict_type`(`menu_id`, `dict_name`, `dict_type`, `status`, `create_by`, `create_time`, `remark`)
SELECT @supervision_agreement_menu_id, '监理方', 'supervisor_party', '0', 'admin', sysdate(), '监造协议台账'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_type` WHERE menu_id = @supervision_agreement_menu_id AND dict_type = 'supervisor_party');
SET @supervisor_party_dict_id := (
  SELECT dict_id FROM `sf_dict_type`
  WHERE menu_id = @supervision_agreement_menu_id AND dict_type = 'supervisor_party'
  LIMIT 1
);

INSERT INTO `sf_dict_type`(`menu_id`, `dict_name`, `dict_type`, `status`, `create_by`, `create_time`, `remark`)
SELECT @supervision_agreement_menu_id, '见证计划分解情况', 'sf_decompose_status', '0', 'admin', sysdate(), '监造协议台账'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_type` WHERE menu_id = @supervision_agreement_menu_id AND dict_type = 'sf_decompose_status');
SET @decompose_status_dict_id := (
  SELECT dict_id FROM `sf_dict_type`
  WHERE menu_id = @supervision_agreement_menu_id AND dict_type = 'sf_decompose_status'
  LIMIT 1
);

INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `list_class`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @agreement_status_dict_id, 1, '监造协议已签订', '监造协议已签订', 'success', 'Y', '0', 'admin', sysdate(), '原型图预置'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE dict_id = @agreement_status_dict_id AND dict_value = '监造协议已签订');
INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `list_class`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @agreement_status_dict_id, 2, '监造协议待签订', '监造协议待签订', 'warning', 'N', '0', 'admin', sysdate(), '原型图预置'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE dict_id = @agreement_status_dict_id AND dict_value = '监造协议待签订');
INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `list_class`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @agreement_status_dict_id, 3, '监造协议洽谈中', '监造协议洽谈中', 'warning', 'N', '0', 'admin', sysdate(), '原型图预置'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE dict_id = @agreement_status_dict_id AND dict_value = '监造协议洽谈中');
INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `list_class`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @agreement_status_dict_id, 4, '无监造', '无监造', 'default', 'N', '0', 'admin', sysdate(), '原型图预置'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE dict_id = @agreement_status_dict_id AND dict_value = '无监造');
INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `list_class`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @agreement_status_dict_id, 5, '核电MQCP', '核电MQCP', 'processing', 'N', '0', 'admin', sysdate(), '原型图预置'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE dict_id = @agreement_status_dict_id AND dict_value = '核电MQCP');
INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `list_class`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @agreement_status_dict_id, 6, '项目MPP，由服务事业部负责', '项目MPP，由服务事业部负责', 'processing', 'N', '0', 'admin', sysdate(), '原型图预置'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE dict_id = @agreement_status_dict_id AND dict_value = '项目MPP，由服务事业部负责');
INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `list_class`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @agreement_status_dict_id, 7, '预投工号，事业部负责', '预投工号，事业部负责', 'processing', 'N', '0', 'admin', sysdate(), '原型图预置'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE dict_id = @agreement_status_dict_id AND dict_value = '预投工号，事业部负责');

INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @supervisor_party_dict_id, 1, 'CNPEC监理', 'CNPEC监理', 'N', '0', 'admin', sysdate(), '原型图预置'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE dict_id = @supervisor_party_dict_id AND dict_value = 'CNPEC监理');
INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @supervisor_party_dict_id, 2, '电能北京', '电能北京', 'N', '0', 'admin', sysdate(), '原型图预置'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE dict_id = @supervisor_party_dict_id AND dict_value = '电能北京');
INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @supervisor_party_dict_id, 3, '西安热工院', '西安热工院', 'N', '0', 'admin', sysdate(), '原型图预置'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE dict_id = @supervisor_party_dict_id AND dict_value = '西安热工院');
INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @supervisor_party_dict_id, 4, '国家能源', '国家能源', 'N', '0', 'admin', sysdate(), '原型图预置'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE dict_id = @supervisor_party_dict_id AND dict_value = '国家能源');
INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @supervisor_party_dict_id, 5, '中核监理', '中核监理', 'N', '0', 'admin', sysdate(), '原型图预置'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE dict_id = @supervisor_party_dict_id AND dict_value = '中核监理');
INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @supervisor_party_dict_id, 6, '中煤工程咨询监理', '中煤工程咨询监理', 'N', '0', 'admin', sysdate(), '原型图预置'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE dict_id = @supervisor_party_dict_id AND dict_value = '中煤工程咨询监理');
INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @supervisor_party_dict_id, 7, '北京中唐电监理', '北京中唐电监理', 'N', '0', 'admin', sysdate(), '原型图预置'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE dict_id = @supervisor_party_dict_id AND dict_value = '北京中唐电监理');
INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @supervisor_party_dict_id, 8, '北京华电万方', '北京华电万方', 'N', '0', 'admin', sysdate(), '原型图预置'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE dict_id = @supervisor_party_dict_id AND dict_value = '北京华电万方');
INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @supervisor_party_dict_id, 9, '北京华电监理', '北京华电监理', 'N', '0', 'admin', sysdate(), '原型图预置'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE dict_id = @supervisor_party_dict_id AND dict_value = '北京华电监理');

INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `list_class`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @decompose_status_dict_id, 1, '未分解', '0', 'default', 'Y', '0', 'admin', sysdate(), '原型图预置'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE dict_id = @decompose_status_dict_id AND dict_value = '0');
INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `list_class`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @decompose_status_dict_id, 2, '部分分解', '1', 'warning', 'N', '0', 'admin', sysdate(), '原型图预置'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE dict_id = @decompose_status_dict_id AND dict_value = '1');
INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `list_class`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @decompose_status_dict_id, 3, '已分解', '2', 'success', 'N', '0', 'admin', sysdate(), '原型图预置'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE dict_id = @decompose_status_dict_id AND dict_value = '2');

INSERT INTO `sf_dict_type`(`menu_id`, `dict_name`, `dict_type`, `status`, `create_by`, `create_time`, `remark`)
SELECT @supervision_agreement_menu_id, '协议风险状态', 'sf_agreement_risk_status', '0', 'admin', sysdate(), '监造协议台账'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_type` WHERE menu_id = @supervision_agreement_menu_id AND dict_type = 'sf_agreement_risk_status');
SET @risk_status_dict_id := (
  SELECT dict_id FROM `sf_dict_type`
  WHERE menu_id = @supervision_agreement_menu_id AND dict_type = 'sf_agreement_risk_status'
  LIMIT 1
);

INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `list_class`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @risk_status_dict_id, 1, '监造协议待签订', '监造协议待签订', 'warning', 'N', '0', 'admin', sysdate(), '风险状态'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE dict_id = @risk_status_dict_id AND dict_value = '监造协议待签订');
INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `list_class`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @risk_status_dict_id, 2, '监造协议洽谈中', '监造协议洽谈中', 'warning', 'N', '0', 'admin', sysdate(), '风险状态'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE dict_id = @risk_status_dict_id AND dict_value = '监造协议洽谈中');

-- ----------------------------
-- 回滚 SQL
-- ----------------------------
-- SET @rollback_supervision_agreement_menu_id := (
--   SELECT `menu_id` FROM `sys_menu`
--   WHERE `perms` = 'basicSettings:supervisionAgreement:list'
--      OR `component` = 'basicSettings/supervisionAgreement/index'
--      OR `path` = 'supervision-agreement'
--   LIMIT 1
-- );
-- DELETE FROM `sf_dict_data`
-- WHERE `dict_id` IN (
--   SELECT `dict_id` FROM `sf_dict_type`
--   WHERE `menu_id` = @rollback_supervision_agreement_menu_id
--     AND `dict_type` IN ('agreement_status', 'supervisor_party', 'sf_decompose_status', 'sf_agreement_risk_status')
-- );
-- DELETE FROM `sf_dict_ref`
-- WHERE `menu_id` = @rollback_supervision_agreement_menu_id
--    OR `dict_id` IN (
--      SELECT `dict_id` FROM `sf_dict_type`
--      WHERE `menu_id` = @rollback_supervision_agreement_menu_id
--        AND `dict_type` IN ('agreement_status', 'supervisor_party', 'sf_decompose_status', 'sf_agreement_risk_status')
--    );
-- DELETE FROM `sf_dict_type`
-- WHERE `menu_id` = @rollback_supervision_agreement_menu_id
--   AND `dict_type` IN ('agreement_status', 'supervisor_party', 'sf_decompose_status', 'sf_agreement_risk_status');
-- DELETE FROM `sys_role_menu`
-- WHERE `menu_id` IN (
--   SELECT `menu_id` FROM `sys_menu`
--   WHERE `perms` LIKE 'basicSettings:supervisionAgreement:%'
--      OR `component` = 'basicSettings/supervisionAgreement/index'
--      OR `path` = 'supervision-agreement'
-- );
-- DELETE FROM `sys_menu`
-- WHERE `perms` LIKE 'basicSettings:supervisionAgreement:%'
--    OR `component` = 'basicSettings/supervisionAgreement/index'
--    OR `path` = 'supervision-agreement';
-- DROP TABLE IF EXISTS `sf_supervision_agreement`;
