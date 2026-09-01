-- ----------------------------
-- 生产调度计划表、导入日志与菜单权限
-- 说明：维护调度会纪要导入后的生产调度计划台账和制造作业计划明细，作为后续见证计划、通知执行和资料归档的数据来源。
-- 约束：重复导入由 Service 按调度周期 + 纪要标题 + del_flag='0' 校验；删除为软删除。
-- ----------------------------

CREATE TABLE IF NOT EXISTS `sf_dispatch_plan` (
  `plan_id` bigint NOT NULL AUTO_INCREMENT COMMENT '生产调度计划ID',
  `plan_cycle` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '调度周期',
  `meeting_title` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '纪要标题',
  `meeting_date` date NOT NULL COMMENT '会议日期，默认取导入日期',
  `source_file_name` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '来源文件名称',
  `manufacturing_plan_count` int NOT NULL DEFAULT 0 COMMENT '制造作业计划数量',
  `action_item_count` int NOT NULL DEFAULT 0 COMMENT '行动项数量',
  `external_service_count` int NOT NULL DEFAULT 0 COMMENT '外部服务数量',
  `equipment_repair_count` int NOT NULL DEFAULT 0 COMMENT '设备修理数量',
  `staff_capability_count` int NOT NULL DEFAULT 0 COMMENT '人员能力数量',
  `del_flag` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '0' COMMENT '删除标记：0未删除，删除后写入本行自增主键值',
  `create_by` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '' COMMENT '创建者',
  `create_time` datetime NULL DEFAULT NULL COMMENT '创建时间',
  `update_by` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '' COMMENT '更新者',
  `update_time` datetime NULL DEFAULT NULL COMMENT '更新时间',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '备注',
  PRIMARY KEY (`plan_id`) USING BTREE,
  KEY `idx_sdp_cycle_title` (`plan_cycle`, `meeting_title`) USING BTREE,
  KEY `idx_sdp_del_flag` (`del_flag`) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 1 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '生产调度计划台账表' ROW_FORMAT = Dynamic;

CREATE TABLE IF NOT EXISTS `sf_dispatch_plan_detail` (
  `detail_id` bigint NOT NULL AUTO_INCREMENT COMMENT '生产调度计划明细ID',
  `plan_id` bigint NOT NULL COMMENT '生产调度计划ID',
  `job_no` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '工号',
  `product_type` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '产品类型',
  `production_line` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '条线',
  `process_name` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '工序',
  `process_value` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '工序字典值',
  `plan_start_date` date NOT NULL COMMENT '计划开始日期',
  `plan_finish_date` date NOT NULL COMMENT '计划完工日期',
  `witness_plan_status` tinyint unsigned NOT NULL DEFAULT 0 COMMENT '厂内见证计划状态（0-，1-已创建）',
  `is_supervised` tinyint unsigned NOT NULL DEFAULT 0 COMMENT '是否监造（0否 1是）',
  `work_area` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '执行工区，存储work_area字典value',
  `del_flag` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '0' COMMENT '删除标记：0未删除，删除后写入本行自增主键值',
  `create_by` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '' COMMENT '创建者',
  `create_time` datetime NULL DEFAULT NULL COMMENT '创建时间',
  `update_by` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '' COMMENT '更新者',
  `update_time` datetime NULL DEFAULT NULL COMMENT '更新时间',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '备注',
  PRIMARY KEY (`detail_id`) USING BTREE,
  KEY `idx_sdpd_plan` (`plan_id`) USING BTREE,
  KEY `idx_sdpd_job` (`job_no`) USING BTREE,
  KEY `idx_sf_dispatch_plan_detail_process_value` (`process_value`) USING BTREE,
  KEY `idx_sdpd_del` (`plan_id`, `del_flag`) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 1 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '生产调度计划制造作业明细表' ROW_FORMAT = Dynamic;

CREATE TABLE IF NOT EXISTS `sf_dispatch_import_log` (
  `log_id` bigint NOT NULL AUTO_INCREMENT COMMENT '导入日志ID',
  `plan_id` bigint NULL DEFAULT NULL COMMENT '生产调度计划ID',
  `plan_cycle` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '调度周期',
  `meeting_title` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '纪要标题',
  `file_name` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '导入文件名称',
  `total_rows` int NOT NULL DEFAULT 0 COMMENT '总行数',
  `success_rows` int NOT NULL DEFAULT 0 COMMENT '成功行数',
  `skipped_rows` int NOT NULL DEFAULT 0 COMMENT '跳过行数',
  `error_count` int NOT NULL DEFAULT 0 COMMENT '错误数量',
  `import_status` char(1) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '0' COMMENT '导入状态（0成功 1部分成功 2失败）',
  `oper_name` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '' COMMENT '操作人',
  `import_time` datetime NOT NULL COMMENT '导入时间',
  `del_flag` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '0' COMMENT '删除标记：0未删除，删除后写入本行自增主键值',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '备注',
  PRIMARY KEY (`log_id`) USING BTREE,
  KEY `idx_sfdil_plan` (`plan_id`) USING BTREE,
  KEY `idx_sfdil_cycle_title` (`plan_cycle`, `meeting_title`) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 1 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '生产调度计划导入日志表' ROW_FORMAT = Dynamic;

CREATE TABLE IF NOT EXISTS `sf_dispatch_import_log_error` (
  `error_id` bigint NOT NULL AUTO_INCREMENT COMMENT '导入错误ID',
  `log_id` bigint NOT NULL COMMENT '导入日志ID',
  `row_number` int NOT NULL COMMENT 'Excel行号',
  `job_no` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL COMMENT '工号',
  `reason` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '错误原因',
  `create_time` datetime NULL DEFAULT NULL COMMENT '创建时间',
  PRIMARY KEY (`error_id`) USING BTREE,
  KEY `idx_sfdile_log` (`log_id`) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 1 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '生产调度计划导入行级错误表' ROW_FORMAT = Dynamic;

-- ----------------------------
-- 菜单权限：生产调度计划
-- ----------------------------
SET @plan_management_parent_id := (
  SELECT menu_id FROM `sys_menu`
  WHERE path = 'planManagement'
     OR perms = 'planManagement'
     OR menu_name = '计划管理'
  LIMIT 1
);
SET @plan_management_parent_id := IFNULL(@plan_management_parent_id, 0);

SET @dispatch_plan_menu_id := (
  SELECT menu_id FROM `sys_menu`
  WHERE menu_type = 'C'
    AND (perms = 'planManagement:productionSchedule:list' OR component = 'planManagement/productionSchedule/index')
  LIMIT 1
);
INSERT INTO `sys_menu` (
  menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache,
  menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark
)
SELECT '生产调度计划', @plan_management_parent_id, 8, 'production-schedule', 'planManagement/productionSchedule/index',
       '', '', 1, 1, 'C', '0', '0', 'planManagement:productionSchedule:list', 'schedule',
       'admin', sysdate(), '', NULL, '生产调度计划菜单'
WHERE @dispatch_plan_menu_id IS NULL;
SET @dispatch_plan_menu_id := COALESCE(@dispatch_plan_menu_id, LAST_INSERT_ID());

INSERT INTO `sys_menu` (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
SELECT '生产调度计划查询', @dispatch_plan_menu_id, 1, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:productionSchedule:query', '#', 'admin', sysdate(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE perms = 'planManagement:productionSchedule:query');
INSERT INTO `sys_menu` (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
SELECT '生产调度计划编辑', @dispatch_plan_menu_id, 2, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:productionSchedule:edit', '#', 'admin', sysdate(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE perms = 'planManagement:productionSchedule:edit');
INSERT INTO `sys_menu` (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
SELECT '生产调度计划复制', @dispatch_plan_menu_id, 3, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:productionSchedule:copy', '#', 'admin', sysdate(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE perms = 'planManagement:productionSchedule:copy');
INSERT INTO `sys_menu` (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
SELECT '生产调度计划删除', @dispatch_plan_menu_id, 4, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:productionSchedule:remove', '#', 'admin', sysdate(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE perms = 'planManagement:productionSchedule:remove');
INSERT INTO `sys_menu` (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
SELECT '生产调度计划导入', @dispatch_plan_menu_id, 5, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:productionSchedule:import', '#', 'admin', sysdate(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE perms = 'planManagement:productionSchedule:import');
INSERT INTO `sys_menu` (menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
SELECT '生产调度计划导出', @dispatch_plan_menu_id, 6, '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:productionSchedule:export', '#', 'admin', sysdate(), '', NULL, ''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE perms = 'planManagement:productionSchedule:export');

-- ponytail: 只给已有菜单管理权限的角色授予新菜单，业务角色由管理员在角色管理中再分配。
INSERT INTO `sys_role_menu` (role_id, menu_id)
SELECT DISTINCT role_menu.role_id, dispatch_menu.menu_id
FROM `sys_role_menu` role_menu
JOIN `sys_menu` menu_permission
  ON menu_permission.menu_id = role_menu.menu_id
 AND menu_permission.perms = 'system:menu:list'
JOIN `sys_menu` dispatch_menu
  ON dispatch_menu.menu_id = @dispatch_plan_menu_id
  OR dispatch_menu.parent_id = @dispatch_plan_menu_id
WHERE NOT EXISTS (
  SELECT 1 FROM `sys_role_menu` exists_role_menu
  WHERE exists_role_menu.role_id = role_menu.role_id
    AND exists_role_menu.menu_id = dispatch_menu.menu_id
);

-- ----------------------------
-- 回滚 SQL
-- ----------------------------
-- SET @rollback_dispatch_plan_menu_id := (
--   SELECT menu_id FROM `sys_menu`
--   WHERE perms = 'planManagement:productionSchedule:list'
--      OR component = 'planManagement/productionSchedule/index'
--      OR path = 'production-schedule'
--   LIMIT 1
-- );
-- DELETE FROM `sys_role_menu`
-- WHERE menu_id IN (
--   SELECT menu_id FROM `sys_menu`
--   WHERE perms LIKE 'planManagement:productionSchedule:%'
--      OR component = 'planManagement/productionSchedule/index'
--      OR menu_id = @rollback_dispatch_plan_menu_id
--      OR parent_id = @rollback_dispatch_plan_menu_id
-- );
-- DELETE FROM `sys_menu`
-- WHERE perms LIKE 'planManagement:productionSchedule:%'
--    OR component = 'planManagement/productionSchedule/index'
--    OR menu_id = @rollback_dispatch_plan_menu_id
--    OR parent_id = @rollback_dispatch_plan_menu_id;
-- DROP TABLE IF EXISTS `sf_dispatch_import_log_error`;
-- DROP TABLE IF EXISTS `sf_dispatch_import_log`;
-- DROP TABLE IF EXISTS `sf_dispatch_plan_detail`;
-- DROP TABLE IF EXISTS `sf_dispatch_plan`;
