-- ----------------------------
-- 工区人员配置表及菜单权限
-- 说明：维护工区与人员的一对多配置关系，供见证计划、流程负责人和资料归集按工区取人。
-- 约束：同一工区只能维护一套配置；关联人员至少一名由后端 Service 校验。
-- ----------------------------

CREATE TABLE IF NOT EXISTS `sf_work_area_staff` (
  `config_id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '工区人员配置ID',
  `work_area` VARCHAR(100) NOT NULL COMMENT '工区，取业务数据字典work_area',
  `sort_order` INT NOT NULL DEFAULT 0 COMMENT '排序号，数字越小越靠前',
  `status` CHAR(1) NOT NULL DEFAULT '0' COMMENT '状态（0启用 1停用）',
  `create_user_id` BIGINT NULL DEFAULT NULL COMMENT '创建人用户ID',
  `del_flag` VARCHAR(20) NOT NULL DEFAULT '0' COMMENT '删除标记：0未删除，删除后写入本行自增主键值',
  `remark` VARCHAR(500) DEFAULT NULL COMMENT '备注轻量富文本内容',
  `create_by` VARCHAR(64) DEFAULT '' COMMENT '创建者',
  `create_time` DATETIME NULL COMMENT '创建时间',
  `update_by` VARCHAR(64) DEFAULT '' COMMENT '更新者',
  `update_time` DATETIME NULL COMMENT '更新时间',
  PRIMARY KEY (`config_id`),
  UNIQUE KEY `uk_sf_work_area_staff_area` (`work_area`, `del_flag`),
  KEY `idx_sf_work_area_staff_sort` (`sort_order`, `config_id`),
  KEY `idx_sf_was_create_user_id` (`create_user_id`),
  KEY `idx_sf_work_area_staff_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='工区人员配置主表';

CREATE TABLE IF NOT EXISTS `sf_work_area_staff_user` (
  `rel_id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '工区人员关联ID',
  `config_id` BIGINT NOT NULL COMMENT '工区人员配置ID',
  `user_id` BIGINT NOT NULL COMMENT '用户ID',
  `user_name` VARCHAR(64) DEFAULT '' COMMENT '用户登录名快照',
  `nick_name` VARCHAR(64) DEFAULT '' COMMENT '用户姓名快照',
  `dept_name` VARCHAR(100) DEFAULT '' COMMENT '部门名称快照',
  PRIMARY KEY (`rel_id`),
  UNIQUE KEY `uk_sf_work_area_staff_user` (`config_id`, `user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='工区关联人员明细表';

SET @basic_settings_menu_id := (
  SELECT `menu_id` FROM `sys_menu`
  WHERE `menu_type` = 'M' AND `path` = 'basic-settings'
  LIMIT 1
);

INSERT INTO `sys_menu`
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
(`menu_name`,`parent_id`,`order_num`,`path`,`component`,`query`,`route_name`,`is_frame`,`is_cache`,`menu_type`,`visible`,`status`,`perms`,`icon`,`create_by`,`create_time`,`update_by`,`update_time`,`remark`)
SELECT '基础设置',0,17,'basic-settings',NULL,'','',1,1,'M','0','0','','setting','admin',SYSDATE(),'',NULL,'业务基础数据目录'
WHERE @basic_settings_menu_id IS NULL;

SET @basic_settings_menu_id := COALESCE(@basic_settings_menu_id, LAST_INSERT_ID());

INSERT INTO `sys_menu`
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
(`menu_name`,`parent_id`,`order_num`,`path`,`component`,`query`,`route_name`,`is_frame`,`is_cache`,`menu_type`,`visible`,`status`,`perms`,`icon`,`create_by`,`create_time`,`update_by`,`update_time`,`remark`)
SELECT '工区设置',@basic_settings_menu_id,2,'work-area','basicSettings/workArea/index','','',1,1,'C','0','0','basicSettings:workArea:list','team','admin',SYSDATE(),'',NULL,'工区人员配置菜单'
WHERE NOT EXISTS (
  SELECT 1 FROM `sys_menu`
  WHERE `perms` = 'basicSettings:workArea:list'
     OR `component` = 'basicSettings/workArea/index'
     OR `path` = 'work-area'
);

SET @work_area_menu_id := (
  SELECT `menu_id` FROM `sys_menu`
  WHERE `perms` = 'basicSettings:workArea:list'
     OR `component` = 'basicSettings/workArea/index'
     OR `path` = 'work-area'
  LIMIT 1
);

INSERT INTO `sys_menu`
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
(`menu_name`,`parent_id`,`order_num`,`path`,`component`,`query`,`route_name`,`is_frame`,`is_cache`,`menu_type`,`visible`,`status`,`perms`,`icon`,`create_by`,`create_time`,`update_by`,`update_time`,`remark`)
SELECT '工区设置查询',@work_area_menu_id,1,'#','','','',1,0,'F','0','0','basicSettings:workArea:query','#','admin',SYSDATE(),'',NULL,''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'basicSettings:workArea:query');

INSERT INTO `sys_menu`
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
(`menu_name`,`parent_id`,`order_num`,`path`,`component`,`query`,`route_name`,`is_frame`,`is_cache`,`menu_type`,`visible`,`status`,`perms`,`icon`,`create_by`,`create_time`,`update_by`,`update_time`,`remark`)
SELECT '工区设置新增',@work_area_menu_id,2,'#','','','',1,0,'F','0','0','basicSettings:workArea:add','#','admin',SYSDATE(),'',NULL,''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'basicSettings:workArea:add');

INSERT INTO `sys_menu`
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
(`menu_name`,`parent_id`,`order_num`,`path`,`component`,`query`,`route_name`,`is_frame`,`is_cache`,`menu_type`,`visible`,`status`,`perms`,`icon`,`create_by`,`create_time`,`update_by`,`update_time`,`remark`)
SELECT '工区设置修改',@work_area_menu_id,3,'#','','','',1,0,'F','0','0','basicSettings:workArea:edit','#','admin',SYSDATE(),'',NULL,''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'basicSettings:workArea:edit');

INSERT INTO `sys_menu`
(`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
(`menu_name`,`parent_id`,`order_num`,`path`,`component`,`query`,`route_name`,`is_frame`,`is_cache`,`menu_type`,`visible`,`status`,`perms`,`icon`,`create_by`,`create_time`,`update_by`,`update_time`,`remark`)
SELECT '工区设置删除',@work_area_menu_id,4,'#','','','',1,0,'F','0','0','basicSettings:workArea:remove','#','admin',SYSDATE(),'',NULL,''
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'basicSettings:workArea:remove');

INSERT INTO `sf_dict_ref` (`dict_id`,`menu_id`,`create_by`,`create_time`)
SELECT `dict_id`, @work_area_menu_id, 'admin', SYSDATE()
FROM `sf_dict_type`
WHERE `dict_type` = 'work_area'
  AND NOT EXISTS (
    SELECT 1 FROM `sf_dict_ref`
    WHERE `dict_id` = `sf_dict_type`.`dict_id`
      AND `menu_id` = @work_area_menu_id
  );

-- ----------------------------
-- 回滚 SQL
-- ----------------------------
-- DELETE FROM `sys_role_menu`
-- WHERE `menu_id` IN (
--   SELECT `menu_id` FROM `sys_menu`
--   WHERE `perms` LIKE 'basicSettings:workArea:%'
--      OR `component` = 'basicSettings/workArea/index'
--      OR `path` = 'work-area'
-- );
--
-- DELETE FROM `sf_dict_ref`
-- WHERE `menu_id` IN (
--   SELECT `menu_id` FROM `sys_menu`
--   WHERE `perms` LIKE 'basicSettings:workArea:%'
--      OR `component` = 'basicSettings/workArea/index'
--      OR `path` = 'work-area'
-- );
--
-- DELETE FROM `sys_menu`
-- WHERE `perms` LIKE 'basicSettings:workArea:%'
--    OR `component` = 'basicSettings/workArea/index'
--    OR `path` = 'work-area';
--
-- DROP TABLE IF EXISTS `sf_work_area_staff_user`;
-- DROP TABLE IF EXISTS `sf_work_area_staff`;
