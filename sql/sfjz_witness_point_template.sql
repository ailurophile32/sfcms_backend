-- ----------------------------
-- 见证点模板表及菜单权限
-- 说明：按原型“基础设置 / 见证点模板”建设模板明细维护能力。
-- 约束：产品类型 + 是否核电 + 工区 + 部件名称 + 见证点 + 作业计划工序共同构成唯一匹配口径。
-- ----------------------------

CREATE TABLE IF NOT EXISTS `sf_witness_point_template` (
  `template_id` bigint NOT NULL AUTO_INCREMENT COMMENT '模板明细ID',
  `product_type` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '产品类型',
  `is_nuclear` tinyint unsigned NOT NULL DEFAULT 0 COMMENT '是否核电（0否 1是）',
  `work_area_value` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '工区字典值',
  `work_area_name` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '工区名称快照',
  `component_name` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '部件名称',
  `witness_point_value` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '见证点字典值',
  `witness_point_name` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '见证点名称快照',
  `plan_process_value` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '作业计划工序字典值',
  `plan_process_name` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '作业计划工序名称快照',
  `match_offset` int NOT NULL DEFAULT 0 COMMENT '匹配修正天数',
  `create_user_id` bigint NULL DEFAULT NULL COMMENT '创建人用户ID',
  `del_flag` varchar(20) NOT NULL DEFAULT '0' COMMENT '删除标记：0未删除，删除后写入本行自增主键值',
  `create_by` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '' COMMENT '创建者',
  `create_time` datetime NULL DEFAULT NULL COMMENT '创建时间',
  `update_by` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '' COMMENT '更新者',
  `update_time` datetime NULL DEFAULT NULL COMMENT '更新时间',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '备注',
  PRIMARY KEY (`template_id`) USING BTREE,
  UNIQUE INDEX `uk_sf_wpt_match` (`product_type`, `is_nuclear`, `work_area_value`, `component_name`, `witness_point_value`, `plan_process_value`, `del_flag`) USING BTREE COMMENT '模板匹配唯一口径',
  INDEX `idx_sf_wpt_query` (`product_type`, `work_area_value`, `component_name`, `witness_point_value`, `is_nuclear`) USING BTREE,
  INDEX `idx_sf_witness_point_template_plan_process` (`plan_process_value`) USING BTREE,
  INDEX `idx_sf_wpt_create_user_id` (`create_user_id`) USING BTREE,
  INDEX `idx_sf_wpt_relation_value` (`work_area_value`, `component_name`, `plan_process_value`, `witness_point_value`) USING BTREE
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
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
SELECT 143, '基础设置', 0, 17, 'basic-settings', NULL, '', '', 1, 1, 'M', '0', '0', '', 'setting', 'admin', sysdate(), '', NULL, '业务基础数据目录'
WHERE @basic_settings_menu_id IS NULL;
SET @basic_settings_menu_id := COALESCE(@basic_settings_menu_id, 143);

SET @witness_template_menu_id := (
  SELECT menu_id FROM `sys_menu`
  WHERE menu_type = 'C' AND perms = 'basicSettings:witnessTemplate:list'
  LIMIT 1
);
INSERT INTO `sys_menu`
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
SELECT 144, '见证点模板', @basic_settings_menu_id, 1, 'witness-template', 'basicSettings/witnessTemplate/index', '', '', 1, 1, 'C', '0', '0', 'basicSettings:witnessTemplate:list', 'profile', 'admin', sysdate(), '', NULL, '见证点模板菜单'
WHERE @witness_template_menu_id IS NULL;
SET @witness_template_menu_id := COALESCE(@witness_template_menu_id, 144);

INSERT INTO `sys_menu`
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
SELECT 145, '见证点模板查询', @witness_template_menu_id, 1, '#', '', '', '', 1, 0, 'F', '0', '0', 'basicSettings:witnessTemplate:query', '#', 'admin', sysdate(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE perms = 'basicSettings:witnessTemplate:query');
INSERT INTO `sys_menu`
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
SELECT 146, '见证点模板新增', @witness_template_menu_id, 2, '#', '', '', '', 1, 0, 'F', '0', '0', 'basicSettings:witnessTemplate:add', '#', 'admin', sysdate(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE perms = 'basicSettings:witnessTemplate:add');
INSERT INTO `sys_menu`
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
SELECT 147, '见证点模板修改', @witness_template_menu_id, 3, '#', '', '', '', 1, 0, 'F', '0', '0', 'basicSettings:witnessTemplate:edit', '#', 'admin', sysdate(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE perms = 'basicSettings:witnessTemplate:edit');
INSERT INTO `sys_menu`
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
SELECT 148, '见证点模板删除', @witness_template_menu_id, 4, '#', '', '', '', 1, 0, 'F', '0', '0', 'basicSettings:witnessTemplate:remove', '#', 'admin', sysdate(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE perms = 'basicSettings:witnessTemplate:remove');
INSERT INTO `sys_menu`
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
SELECT 149, '见证点模板导入', @witness_template_menu_id, 5, '#', '', '', '', 1, 0, 'F', '0', '0', 'basicSettings:witnessTemplate:import', '#', 'admin', sysdate(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE perms = 'basicSettings:witnessTemplate:import');
INSERT INTO `sys_menu`
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
SELECT 150, '见证点模板导出', @witness_template_menu_id, 6, '#', '', '', '', 1, 0, 'F', '0', '0', 'basicSettings:witnessTemplate:export', '#', 'admin', sysdate(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE perms = 'basicSettings:witnessTemplate:export');

-- ----------------------------
-- 回滚 SQL
-- ----------------------------
-- DELETE FROM `sys_role_menu` WHERE `menu_id` IN (143, 144, 145, 146, 147, 148, 149, 150);
-- DELETE FROM `sys_menu` WHERE `menu_id` IN (150, 149, 148, 147, 146, 145, 144, 143);
-- DROP TABLE IF EXISTS `sf_witness_point_template`;
