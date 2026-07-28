-- ----------------------------
-- 见证点模板表及菜单权限
-- 说明：按原型“基础设置 / 见证点模板”建设模板明细维护能力。
-- 约束：产品类型 + 工区 + 部件名称 + 作业计划工序共同构成唯一匹配口径。
-- ----------------------------

CREATE TABLE IF NOT EXISTS `sf_witness_point_template` (
  `template_id` bigint NOT NULL AUTO_INCREMENT COMMENT '模板明细ID',
  `product_type` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '产品类型',
  `is_nuclear` tinyint unsigned NOT NULL DEFAULT 0 COMMENT '是否核电（0否 1是）',
  `work_area` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '工区',
  `component_name` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '部件名称',
  `witness_point` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '见证点',
  `plan_process` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '作业计划工序',
  `match_offset` int NOT NULL DEFAULT 0 COMMENT '匹配修正天数',
  `status` char(1) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '0' COMMENT '状态（0正常 1停用）',
  `create_user_id` bigint NULL DEFAULT NULL COMMENT '创建人用户ID',
  `create_by` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '' COMMENT '创建者',
  `create_time` datetime NULL DEFAULT NULL COMMENT '创建时间',
  `update_by` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '' COMMENT '更新者',
  `update_time` datetime NULL DEFAULT NULL COMMENT '更新时间',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '备注',
  PRIMARY KEY (`template_id`) USING BTREE,
  UNIQUE INDEX `uk_sf_wpt_match` (`product_type`, `work_area`, `component_name`, `plan_process`) USING BTREE COMMENT '模板匹配唯一口径',
  INDEX `idx_sf_wpt_query` (`product_type`, `work_area`, `component_name`, `witness_point`, `is_nuclear`) USING BTREE,
  INDEX `idx_sf_witness_point_template_plan_process` (`plan_process`) USING BTREE,
  INDEX `idx_sf_wpt_create_user_id` (`create_user_id`) USING BTREE,
  INDEX `idx_sf_wpt_relation` (`status`, `work_area`, `component_name`, `plan_process`, `witness_point`) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 1 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '见证点模板明细表' ROW_FORMAT = Dynamic;

-- ----------------------------
-- 菜单权限：基础设置 / 见证点模板
-- 注意：如生产库已存在相同 path 或 perms，请先核对后再执行。
-- ----------------------------
SET @basic_settings_menu_id := (
  SELECT menu_id FROM `sys_menu`
  WHERE menu_type = 'M' AND path = 'basic-settings'
  LIMIT 1
);
INSERT INTO `sys_menu`
SELECT 2000, '基础设置', 0, 17, 'basic-settings', NULL, '', '', 1, 1, 'M', '0', '0', '', 'setting', 'admin', sysdate(), '', NULL, '业务基础数据目录'
WHERE @basic_settings_menu_id IS NULL;
SET @basic_settings_menu_id := COALESCE(@basic_settings_menu_id, 2000);

SET @witness_template_menu_id := (
  SELECT menu_id FROM `sys_menu`
  WHERE menu_type = 'C' AND perms = 'basicSettings:witnessTemplate:list'
  LIMIT 1
);
INSERT INTO `sys_menu`
SELECT 2001, '见证点模板', @basic_settings_menu_id, 1, 'witness-template', 'basicSettings/witnessTemplate/index', '', '', 1, 1, 'C', '0', '0', 'basicSettings:witnessTemplate:list', 'profile', 'admin', sysdate(), '', NULL, '见证点模板菜单'
WHERE @witness_template_menu_id IS NULL;
SET @witness_template_menu_id := COALESCE(@witness_template_menu_id, 2001);

INSERT INTO `sys_menu`
SELECT 2002, '见证点模板查询', @witness_template_menu_id, 1, '#', '', '', '', 1, 0, 'F', '0', '0', 'basicSettings:witnessTemplate:query', '#', 'admin', sysdate(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE perms = 'basicSettings:witnessTemplate:query');
INSERT INTO `sys_menu`
SELECT 2003, '见证点模板新增', @witness_template_menu_id, 2, '#', '', '', '', 1, 0, 'F', '0', '0', 'basicSettings:witnessTemplate:add', '#', 'admin', sysdate(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE perms = 'basicSettings:witnessTemplate:add');
INSERT INTO `sys_menu`
SELECT 2004, '见证点模板修改', @witness_template_menu_id, 3, '#', '', '', '', 1, 0, 'F', '0', '0', 'basicSettings:witnessTemplate:edit', '#', 'admin', sysdate(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE perms = 'basicSettings:witnessTemplate:edit');
INSERT INTO `sys_menu`
SELECT 2005, '见证点模板删除', @witness_template_menu_id, 4, '#', '', '', '', 1, 0, 'F', '0', '0', 'basicSettings:witnessTemplate:remove', '#', 'admin', sysdate(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE perms = 'basicSettings:witnessTemplate:remove');
INSERT INTO `sys_menu`
SELECT 2006, '见证点模板导入', @witness_template_menu_id, 5, '#', '', '', '', 1, 0, 'F', '0', '0', 'basicSettings:witnessTemplate:import', '#', 'admin', sysdate(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE perms = 'basicSettings:witnessTemplate:import');
INSERT INTO `sys_menu`
SELECT 2007, '见证点模板导出', @witness_template_menu_id, 6, '#', '', '', '', 1, 0, 'F', '0', '0', 'basicSettings:witnessTemplate:export', '#', 'admin', sysdate(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE perms = 'basicSettings:witnessTemplate:export');

-- ----------------------------
-- 回滚 SQL
-- ----------------------------
-- DELETE FROM `sys_role_menu` WHERE `menu_id` IN (2000, 2001, 2002, 2003, 2004, 2005, 2006, 2007);
-- DELETE FROM `sys_menu` WHERE `menu_id` IN (2007, 2006, 2005, 2004, 2003, 2002, 2001, 2000);
-- DROP TABLE IF EXISTS `sf_witness_point_template`;
