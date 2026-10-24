-- ----------------------------
-- 监造协议台账表、菜单权限和业务字典
-- 说明：按原型左侧导航一级菜单“监造协议台账”建设协议台账维护能力。
-- 约束：有效记录按厂内工号及容量全局唯一，软删除历史不影响同工号重新创建。
-- ----------------------------

CREATE TABLE IF NOT EXISTS `sf_supervision_agreement` (
  `agreement_id` bigint NOT NULL AUTO_INCREMENT COMMENT '监造协议台账ID',
  `factory_job_no_capacity` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '厂内工号及容量',
  `schedule_p1` date NULL DEFAULT NULL COMMENT '排产情况（P1）',
  `product_type` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '见证点模板产品类型；历史数据允许为空',
  `is_nuclear` tinyint unsigned NOT NULL DEFAULT 0 COMMENT '是否核电（0否 1是）',
  `project_name` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '项目名称',
  `agreement_status` tinyint unsigned NULL DEFAULT NULL COMMENT '签订情况（0监造协议已签订 1监造协议待签订 2监造协议洽谈中 3无监造 4核电MQCP 5项目MPP由服务事业部负责 6预投工号事业部负责）',
  `supervisor_party` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '' COMMENT '监理方编码（0CNPEC监理 1电能北京 2西安热工院 3国家能源 4中核监理 5中煤工程咨询监理 6北京中唐电监理 7北京华电万方 8北京华电监理）',
  `supervisors` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '' COMMENT '监理，多人用/分隔',
  `decompose_status` char(1) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '0' COMMENT '见证计划分解情况：0未分解 1部分分解 2已分解',
  `owner_names` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '' COMMENT '负责人，多人用/分隔',
  `has_ab_witness` tinyint unsigned NOT NULL DEFAULT 0 COMMENT '是否含A、B类见证点（0否 1是）',
  `internal_witness_count` int NULL DEFAULT NULL COMMENT '厂内见证点数（不含R点）',
  `supplier_witness_count` int NULL DEFAULT NULL COMMENT '供方见证点数',
  `focus_content` varchar(1000) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '' COMMENT '需重点关注内容',
  `attachment_json` text CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL COMMENT '协议附件或来源文件元数据JSON',
  `source_file_name` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '' COMMENT '来源文件名称',
  `remind_status` char(1) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '0' COMMENT '提醒状态：0未提醒 1已提醒 2已处理',
  `del_flag` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '0' COMMENT '删除标记：0未删除，删除后写入本行自增主键值',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '备注',
  `create_by` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '' COMMENT '创建者',
  `create_time` datetime NULL DEFAULT NULL COMMENT '创建时间',
  `update_by` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '' COMMENT '更新者',
  `update_time` datetime NULL DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`agreement_id`) USING BTREE,
  UNIQUE INDEX `uk_sf_sa_job_del_flag`(`factory_job_no_capacity` ASC, `del_flag` ASC) USING BTREE COMMENT '同一工号只允许一条有效台账，逻辑删除后可重建',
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
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
(
  menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
  menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark
)
SELECT '监造协议台账', 0, 4, 'supervision-agreement', 'basicSettings/supervisionAgreement/index',
       '', '', 1, 1, 'C', '0', '0', 'basicSettings:supervisionAgreement:list', 'profile',
       'admin', sysdate(), '', NULL, '监造协议台账菜单'
WHERE @supervision_agreement_menu_id IS NULL;
SET @supervision_agreement_menu_id := COALESCE(@supervision_agreement_menu_id, LAST_INSERT_ID());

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

INSERT INTO `sys_menu` (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
SELECT '监造协议台账查询', @supervision_agreement_menu_id, 1, '#', '', '', '', 1, 0, 'F', '0', '0', 'basicSettings:supervisionAgreement:query', '#', 'admin', sysdate(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE perms = 'basicSettings:supervisionAgreement:query');
INSERT INTO `sys_menu` (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
SELECT '监造协议台账新增', @supervision_agreement_menu_id, 2, '#', '', '', '', 1, 0, 'F', '0', '0', 'basicSettings:supervisionAgreement:add', '#', 'admin', sysdate(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE perms = 'basicSettings:supervisionAgreement:add');
INSERT INTO `sys_menu` (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
SELECT '监造协议台账修改', @supervision_agreement_menu_id, 3, '#', '', '', '', 1, 0, 'F', '0', '0', 'basicSettings:supervisionAgreement:edit', '#', 'admin', sysdate(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE perms = 'basicSettings:supervisionAgreement:edit');
INSERT INTO `sys_menu` (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
SELECT '监造协议台账删除', @supervision_agreement_menu_id, 4, '#', '', '', '', 1, 0, 'F', '0', '0', 'basicSettings:supervisionAgreement:remove', '#', 'admin', sysdate(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE perms = 'basicSettings:supervisionAgreement:remove');
INSERT INTO `sys_menu` (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
SELECT '监造协议台账导入', @supervision_agreement_menu_id, 5, '#', '', '', '', 1, 0, 'F', '0', '0', 'basicSettings:supervisionAgreement:import', '#', 'admin', sysdate(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE perms = 'basicSettings:supervisionAgreement:import');
INSERT INTO `sys_menu` (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
SELECT '监造协议台账导出', @supervision_agreement_menu_id, 6, '#', '', '', '', 1, 0, 'F', '0', '0', 'basicSettings:supervisionAgreement:export', '#', 'admin', sysdate(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE perms = 'basicSettings:supervisionAgreement:export');

INSERT IGNORE INTO `sys_role_menu` (`role_id`, `menu_id`)
SELECT DISTINCT role_menu.`role_id`, supervision_menu.`menu_id`
FROM `sys_role_menu` role_menu
JOIN `sys_menu` seed_menu
  ON seed_menu.`menu_id` = role_menu.`menu_id`
JOIN `sys_menu` supervision_menu
  ON supervision_menu.`perms` = 'basicSettings:supervisionAgreement:list'
  OR supervision_menu.`perms` LIKE 'basicSettings:supervisionAgreement:%'
WHERE seed_menu.`menu_id` = 1
   OR seed_menu.`menu_id` = 143
   OR seed_menu.`perms` IN (
        'basicSettings:witnessTemplate:list',
        'basicSettings:workArea:list'
      );

-- ----------------------------
-- 业务字典：签订情况、监理方
-- ----------------------------
INSERT INTO `sf_dict_type`(`menu_id`, `dict_name`, `dict_type`, `status`, `create_by`, `create_time`, `remark`)
SELECT @supervision_agreement_menu_id, '签订情况', 'agreement_status', '0', 'admin', sysdate(), '监造协议台账'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_type` WHERE dict_type = 'agreement_status');
SET @agreement_status_dict_id := (
  SELECT dict_id FROM `sf_dict_type`
  WHERE dict_type = 'agreement_status'
  LIMIT 1
);

INSERT INTO `sf_dict_type`(`menu_id`, `dict_name`, `dict_type`, `status`, `create_by`, `create_time`, `remark`)
SELECT @supervision_agreement_menu_id, '监理方', 'supervisor_party', '0', 'admin', sysdate(), '监造协议台账'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_type` WHERE dict_type = 'supervisor_party');
SET @supervisor_party_dict_id := (
  SELECT dict_id FROM `sf_dict_type`
  WHERE dict_type = 'supervisor_party'
  LIMIT 1
);

INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `list_class`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @agreement_status_dict_id, 1, '监造协议已签订', '0', 'success', 0, '0', 'admin', sysdate(), '原型图预置'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE dict_id = @agreement_status_dict_id AND dict_value = '0');
INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `list_class`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @agreement_status_dict_id, 2, '监造协议待签订', '1', 'warning', 0, '0', 'admin', sysdate(), '原型图预置'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE dict_id = @agreement_status_dict_id AND dict_value = '1');
INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `list_class`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @agreement_status_dict_id, 3, '监造协议洽谈中', '2', 'warning', 0, '0', 'admin', sysdate(), '原型图预置'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE dict_id = @agreement_status_dict_id AND dict_value = '2');
INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `list_class`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @agreement_status_dict_id, 4, '无监造', '3', 'default', 0, '0', 'admin', sysdate(), '原型图预置'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE dict_id = @agreement_status_dict_id AND dict_value = '3');
INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `list_class`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @agreement_status_dict_id, 5, '核电MQCP', '4', 'processing', 0, '0', 'admin', sysdate(), '原型图预置'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE dict_id = @agreement_status_dict_id AND dict_value = '4');
INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `list_class`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @agreement_status_dict_id, 6, '项目MPP，由服务事业部负责', '5', 'processing', 0, '0', 'admin', sysdate(), '原型图预置'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE dict_id = @agreement_status_dict_id AND dict_value = '5');
INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `list_class`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @agreement_status_dict_id, 7, '预投工号，事业部负责', '6', 'processing', 0, '0', 'admin', sysdate(), '原型图预置'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE dict_id = @agreement_status_dict_id AND dict_value = '6');

INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @supervisor_party_dict_id, 1, 'CNPEC监理', '0', 0, '0', 'admin', sysdate(), '原型图预置'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE dict_id = @supervisor_party_dict_id AND dict_value = '0');
INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @supervisor_party_dict_id, 2, '电能北京', '1', 0, '0', 'admin', sysdate(), '原型图预置'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE dict_id = @supervisor_party_dict_id AND dict_value = '1');
INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @supervisor_party_dict_id, 3, '西安热工院', '2', 0, '0', 'admin', sysdate(), '原型图预置'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE dict_id = @supervisor_party_dict_id AND dict_value = '2');
INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @supervisor_party_dict_id, 4, '国家能源', '3', 0, '0', 'admin', sysdate(), '原型图预置'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE dict_id = @supervisor_party_dict_id AND dict_value = '3');
INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @supervisor_party_dict_id, 5, '中核监理', '4', 0, '0', 'admin', sysdate(), '原型图预置'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE dict_id = @supervisor_party_dict_id AND dict_value = '4');
INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @supervisor_party_dict_id, 6, '中煤工程咨询监理', '5', 0, '0', 'admin', sysdate(), '原型图预置'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE dict_id = @supervisor_party_dict_id AND dict_value = '5');
INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @supervisor_party_dict_id, 7, '北京中唐电监理', '6', 0, '0', 'admin', sysdate(), '原型图预置'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE dict_id = @supervisor_party_dict_id AND dict_value = '6');
INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @supervisor_party_dict_id, 8, '北京华电万方', '7', 0, '0', 'admin', sysdate(), '原型图预置'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE dict_id = @supervisor_party_dict_id AND dict_value = '7');
INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @supervisor_party_dict_id, 9, '北京华电监理', '8', 0, '0', 'admin', sysdate(), '原型图预置'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE dict_id = @supervisor_party_dict_id AND dict_value = '8');

-- 协议风险识别内部配置，不作为台账字段下拉字典
INSERT INTO `sf_dict_type`(`menu_id`, `dict_name`, `dict_type`, `status`, `create_by`, `create_time`, `remark`)
SELECT @supervision_agreement_menu_id, '协议风险状态', 'sf_agreement_risk_status', '0', 'admin', sysdate(), '监造协议台账'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_type` WHERE dict_type = 'sf_agreement_risk_status');
SET @risk_status_dict_id := (
  SELECT dict_id FROM `sf_dict_type`
  WHERE dict_type = 'sf_agreement_risk_status'
  LIMIT 1
);

INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `list_class`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @risk_status_dict_id, 1, '监造协议待签订', '1', 'warning', 0, '0', 'admin', sysdate(), '风险状态'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE dict_id = @risk_status_dict_id AND dict_value = '1');
INSERT INTO `sf_dict_data`(`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `list_class`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT @risk_status_dict_id, 2, '监造协议洽谈中', '2', 'warning', 0, '0', 'admin', sysdate(), '风险状态'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE dict_id = @risk_status_dict_id AND dict_value = '2');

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
