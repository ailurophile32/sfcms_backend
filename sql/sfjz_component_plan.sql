-- ----------------------------
-- 部套件计划表、菜单权限与工区字典引用
-- 说明：维护月度部套件作业计划和工序明细，为厂内见证计划联动提供前序计划数据。
-- 约束：计划年月每月唯一；同一计划下工号、名称、工序、工区构成明细唯一口径。
-- ----------------------------

CREATE TABLE IF NOT EXISTS `sf_component_plan` (
  `plan_id` bigint NOT NULL AUTO_INCREMENT COMMENT '部套件计划ID',
  `plan_month` char(7) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '计划年月，格式yyyy-MM',
  `source_file_name` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '来源文件名称',
  `detail_count` int NOT NULL DEFAULT 0 COMMENT '明细条数',
  `job_no_count` int NOT NULL DEFAULT 0 COMMENT '工号数量',
  `del_flag` char(1) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '0' COMMENT '删除标志（0代表存在 2代表删除）',
  `create_by` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '' COMMENT '创建者',
  `create_time` datetime NULL DEFAULT NULL COMMENT '创建时间',
  `update_by` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '' COMMENT '更新者',
  `update_time` datetime NULL DEFAULT NULL COMMENT '更新时间',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '备注',
  PRIMARY KEY (`plan_id`) USING BTREE,
  UNIQUE KEY `uk_sf_component_plan_month` (`plan_month`) USING BTREE,
  KEY `idx_sf_cp_del_flag` (`del_flag`) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 1 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '部套件月度计划表' ROW_FORMAT = Dynamic;

CREATE TABLE IF NOT EXISTS `sf_component_plan_detail` (
  `detail_id` bigint NOT NULL AUTO_INCREMENT COMMENT '部套件计划明细ID',
  `plan_id` bigint NOT NULL COMMENT '部套件计划ID',
  `job_no` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '工号',
  `component_name` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '名称',
  `process_name` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '工序',
  `process_value` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '工序业务字典值，匹配plan_process字典value',
  `start_date` date NOT NULL COMMENT '开工日期',
  `finish_date` date NOT NULL COMMENT '完工日期',
  `work_area` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '工区',
  `del_flag` char(1) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '0' COMMENT '删除标志（0代表存在 2代表删除）',
  `create_by` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '' COMMENT '创建者',
  `create_time` datetime NULL DEFAULT NULL COMMENT '创建时间',
  `update_by` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '' COMMENT '更新者',
  `update_time` datetime NULL DEFAULT NULL COMMENT '更新时间',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '备注',
  PRIMARY KEY (`detail_id`) USING BTREE,
  UNIQUE KEY `uk_sf_cpd_unique` (`plan_id`, `job_no`, `component_name`, `process_name`, `work_area`) USING BTREE,
  KEY `idx_sf_cpd_plan` (`plan_id`) USING BTREE,
  KEY `idx_sf_cpd_process_value` (`process_value`) USING BTREE,
  KEY `idx_sf_cpd_plan_del` (`plan_id`, `del_flag`) USING BTREE,
  KEY `idx_sf_cpd_job` (`job_no`) USING BTREE,
  KEY `idx_sf_cpd_work_area` (`work_area`) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 1 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '部套件计划工序明细表' ROW_FORMAT = Dynamic;

-- ----------------------------
-- 菜单权限：部套件计划
-- ----------------------------
SET @component_plan_menu_id := (
  SELECT menu_id FROM `sys_menu`
  WHERE menu_type = 'C'
    AND (perms = 'planManagement:componentPlan:list' OR component = 'planManagement/componentPlan/index')
  LIMIT 1
);
INSERT INTO `sys_menu` (
  menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
  menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark
)
SELECT '部套件计划', 0, 7, 'component-plan', 'planManagement/componentPlan/index',
       '', '', 1, 1, 'C', '0', '0', 'planManagement:componentPlan:list', 'appstore',
       'admin', sysdate(), '', NULL, '部套件计划菜单'
WHERE @component_plan_menu_id IS NULL;
SET @component_plan_menu_id := COALESCE(@component_plan_menu_id, LAST_INSERT_ID());

INSERT INTO `sys_menu` (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
SELECT '部套件计划查询', @component_plan_menu_id, 1, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:componentPlan:query', '#', 'admin', sysdate(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE perms = 'planManagement:componentPlan:query');
INSERT INTO `sys_menu` (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
SELECT '部套件计划新增', @component_plan_menu_id, 2, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:componentPlan:add', '#', 'admin', sysdate(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE perms = 'planManagement:componentPlan:add');
INSERT INTO `sys_menu` (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
SELECT '部套件计划修改', @component_plan_menu_id, 3, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:componentPlan:edit', '#', 'admin', sysdate(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE perms = 'planManagement:componentPlan:edit');
INSERT INTO `sys_menu` (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
SELECT '部套件计划删除', @component_plan_menu_id, 4, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:componentPlan:remove', '#', 'admin', sysdate(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE perms = 'planManagement:componentPlan:remove');
INSERT INTO `sys_menu` (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
SELECT '部套件计划导入', @component_plan_menu_id, 5, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:componentPlan:import', '#', 'admin', sysdate(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE perms = 'planManagement:componentPlan:import');
INSERT INTO `sys_menu` (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
SELECT '部套件计划导出', @component_plan_menu_id, 6, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:componentPlan:export', '#', 'admin', sysdate(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE perms = 'planManagement:componentPlan:export');

-- ponytail: 只给已有菜单管理权限的角色授权；业务角色由管理员在角色管理中再分配。
INSERT INTO `sys_role_menu` (role_id, menu_id)
SELECT DISTINCT role_menu.role_id, component_menu.menu_id
FROM `sys_role_menu` role_menu
JOIN `sys_menu` menu_permission
  ON menu_permission.menu_id = role_menu.menu_id
 AND menu_permission.perms = 'system:menu:list'
JOIN `sys_menu` component_menu
  ON component_menu.menu_id = @component_plan_menu_id
  OR component_menu.parent_id = @component_plan_menu_id
WHERE NOT EXISTS (
  SELECT 1 FROM `sys_role_menu` exists_role_menu
  WHERE exists_role_menu.role_id = role_menu.role_id
    AND exists_role_menu.menu_id = component_menu.menu_id
);

-- ----------------------------
-- 工区业务字典：缺失时初始化，存在时只补引用页
-- ----------------------------
SET @work_area_dict_id := (
  SELECT dict_id FROM `sf_dict_type`
  WHERE dict_type = 'work_area'
  LIMIT 1
);
SET @work_area_created := IF(@work_area_dict_id IS NULL, 1, 0);
INSERT INTO `sf_dict_type` (
  menu_id, dict_name, dict_type, status, create_by, create_time, update_by, update_time, remark
)
SELECT @component_plan_menu_id, '工区', 'work_area', '0', 'admin', sysdate(), '', NULL, '部套件计划脚本初始化'
WHERE @work_area_dict_id IS NULL;
SET @work_area_dict_id := COALESCE(@work_area_dict_id, LAST_INSERT_ID());

INSERT INTO `sf_dict_data` (dict_id, dict_sort, dict_label, dict_value, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark)
SELECT @work_area_dict_id, 1, '试装', '1', NULL, NULL, 0, '0', 'admin', sysdate(), '', NULL, '部套件计划脚本初始化'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE dict_id = @work_area_dict_id AND dict_label = '试装');
INSERT INTO `sf_dict_data` (dict_id, dict_sort, dict_label, dict_value, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark)
SELECT @work_area_dict_id, 2, '线圈', '2', NULL, NULL, 0, '0', 'admin', sysdate(), '', NULL, '部套件计划脚本初始化'
WHERE NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE dict_id = @work_area_dict_id AND dict_label = '线圈');
UPDATE `sf_dict_data`
SET dict_value = CASE dict_label WHEN '试装' THEN '1' WHEN '线圈' THEN '2' END,
    update_by = 'admin',
    update_time = sysdate()
WHERE dict_id = @work_area_dict_id
  AND dict_label IN ('试装', '线圈')
  AND status = '0'
  AND dict_value <> CASE dict_label WHEN '试装' THEN '1' WHEN '线圈' THEN '2' END;
INSERT INTO `sf_dict_data` (dict_id, dict_sort, dict_label, dict_value, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark)
SELECT @work_area_dict_id, 3, '电装工区', '电装工区', NULL, NULL, 0, '0', 'admin', sysdate(), '', NULL, '部套件计划脚本初始化'
WHERE @work_area_created = 1 AND NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE dict_id = @work_area_dict_id AND dict_value = '电装工区');
INSERT INTO `sf_dict_data` (dict_id, dict_sort, dict_label, dict_value, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark)
SELECT @work_area_dict_id, 4, '金工工区', '金工工区', NULL, NULL, 0, '0', 'admin', sysdate(), '', NULL, '部套件计划脚本初始化'
WHERE @work_area_created = 1 AND NOT EXISTS (SELECT 1 FROM `sf_dict_data` WHERE dict_id = @work_area_dict_id AND dict_value = '金工工区');

INSERT INTO `sf_dict_ref` (dict_id, menu_id, create_by, create_time)
SELECT @work_area_dict_id, @component_plan_menu_id, 'admin', sysdate()
WHERE @work_area_dict_id IS NOT NULL
  AND @component_plan_menu_id IS NOT NULL
  AND NOT EXISTS (
    SELECT 1 FROM `sf_dict_ref`
    WHERE dict_id = @work_area_dict_id AND menu_id = @component_plan_menu_id
  );

-- ----------------------------
-- 回滚 SQL
-- ----------------------------
-- SET @rollback_component_plan_menu_id := (
--   SELECT menu_id FROM `sys_menu`
--   WHERE perms = 'planManagement:componentPlan:list'
--      OR component = 'planManagement/componentPlan/index'
--      OR path = 'component-plan'
--   LIMIT 1
-- );
-- DELETE FROM `sys_role_menu`
-- WHERE menu_id IN (
--   SELECT menu_id FROM `sys_menu`
--   WHERE perms LIKE 'planManagement:componentPlan:%'
--      OR component = 'planManagement/componentPlan/index'
--      OR menu_id = @rollback_component_plan_menu_id
--      OR parent_id = @rollback_component_plan_menu_id
-- );
-- DELETE FROM `sf_dict_ref` WHERE menu_id = @rollback_component_plan_menu_id;
-- SET @rollback_work_area_dict_id := (
--   SELECT dict_id FROM `sf_dict_type`
--   WHERE dict_type = 'work_area'
--     AND remark = '部套件计划脚本初始化'
--   LIMIT 1
-- );
-- DELETE FROM `sf_dict_data`
-- WHERE dict_id = @rollback_work_area_dict_id
--   AND remark = '部套件计划脚本初始化';
-- DELETE FROM `sf_dict_type`
-- WHERE dict_id = @rollback_work_area_dict_id
--   AND NOT EXISTS (
--     SELECT 1 FROM (
--       SELECT dict_id FROM `sf_dict_data`
--     ) remain_dict_data
--     WHERE remain_dict_data.dict_id = @rollback_work_area_dict_id
--   );
-- DELETE FROM `sys_menu`
-- WHERE perms LIKE 'planManagement:componentPlan:%'
--    OR component = 'planManagement/componentPlan/index'
--    OR menu_id = @rollback_component_plan_menu_id
--    OR parent_id = @rollback_component_plan_menu_id;
-- DROP TABLE IF EXISTS `sf_component_plan_detail`;
-- DROP TABLE IF EXISTS `sf_component_plan`;
