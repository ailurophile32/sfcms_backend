-- 供方见证计划完整升级脚本（MySQL 8.0）。
-- 包含：计划主表、不可变操作日志、见证通知双来源字段/约束、页面菜单、按钮权限和管理员授权。
-- 本脚本可重复执行；MySQL DDL 会隐式提交，START TRANSACTION 主要保护菜单和授权等 DML。
START TRANSACTION;

CREATE TABLE IF NOT EXISTS sf_supplier_witness_plan (
  plan_id bigint NOT NULL AUTO_INCREMENT COMMENT '供方见证计划ID',
  active_key char(64) DEFAULT NULL COMMENT '未删除记录业务唯一键',
  job_no varchar(100) NOT NULL COMMENT '工号',
  project_name varchar(200) NOT NULL DEFAULT '' COMMENT '项目',
  plan_basis tinyint unsigned DEFAULT NULL COMMENT '计划依据类型（编码由后端元数据提供）',
  component_name varchar(100) NOT NULL COMMENT '部件名称',
  plan_process varchar(100) NOT NULL DEFAULT '' COMMENT '工序，可空',
  witness_point varchar(100) NOT NULL COMMENT '见证点',
  planned_witness_date date DEFAULT NULL COMMENT '计划见证日期',
  notice_work_days int unsigned NOT NULL DEFAULT 0 COMMENT '提前通知天数',
  notice_date date DEFAULT NULL COMMENT '手工提前通知日期',
  owner_name varchar(64) NOT NULL DEFAULT '' COMMENT '负责人姓名快照',
  witness_result tinyint unsigned NOT NULL DEFAULT 0 COMMENT '见证结果（编码由后端元数据提供）',
  supplier_name varchar(200) NOT NULL DEFAULT '' COMMENT '供方',
  supplier_contact varchar(64) NOT NULL DEFAULT '' COMMENT '供方联系人',
  supplier_phone varchar(50) NOT NULL DEFAULT '' COMMENT '供方联系电话',
  supervision_unit varchar(200) NOT NULL DEFAULT '' COMMENT '监理单位',
  supervision_representative varchar(64) NOT NULL DEFAULT '' COMMENT '监理方代表',
  supervision_phone varchar(50) NOT NULL DEFAULT '' COMMENT '监理联系电话',
  purchase_owner_name varchar(64) NOT NULL DEFAULT '' COMMENT '采购条线负责人',
  product_storage_date date DEFAULT NULL COMMENT '产品入库期',
  mqcp_flag tinyint unsigned NOT NULL DEFAULT 0 COMMENT '是否已上MQCP平台（0否 1是）',
  is_nuclear tinyint unsigned NOT NULL DEFAULT 0 COMMENT '是否核电（0否 1是），由监造协议台账判定',
  plan_status tinyint unsigned NOT NULL DEFAULT 0 COMMENT '计划状态（0待下达 1已下达待确认 2待发通知单 3待执行 4执行中 5执行完毕）',
  current_notice_id bigint DEFAULT NULL COMMENT '当前有效见证通知ID',
  current_notice_no varchar(100) DEFAULT NULL COMMENT '当前有效见证通知编号',
  notice_version int unsigned NOT NULL DEFAULT 0 COMMENT '累计通知版本',
  actual_witness_date date DEFAULT NULL COMMENT '实际见证日期',
  exception_note varchar(500) NOT NULL DEFAULT '' COMMENT '异常说明',
  version int unsigned NOT NULL DEFAULT 0 COMMENT '计划内容乐观锁版本',
  del_flag varchar(20) NOT NULL DEFAULT '0' COMMENT '删除标记：0未删除，删除后写入本行计划ID',
  create_by varchar(64) NOT NULL DEFAULT '',
  create_time datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_by varchar(64) NOT NULL DEFAULT '',
  update_time datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  remark varchar(500) NOT NULL DEFAULT '',
  PRIMARY KEY (plan_id),
  UNIQUE KEY uk_sf_swp_active_key (active_key),
  KEY idx_sf_swp_status_date (del_flag, plan_status, planned_witness_date),
  KEY idx_sf_swp_job (del_flag, job_no),
  KEY idx_sf_swp_supplier (del_flag, supplier_name),
  KEY idx_sf_swp_current_notice (current_notice_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='供方见证计划';
-- Java/前端接口字段为 noticeDays，数据库保留历史物理列 notice_work_days，避免老库升级前列表不可用。
SET @sf_swp_notice_days_sql := IF(
  EXISTS (SELECT 1 FROM information_schema.columns
          WHERE table_schema = DATABASE() AND table_name = 'sf_supplier_witness_plan' AND column_name = 'notice_days')
  AND NOT EXISTS (SELECT 1 FROM information_schema.columns
          WHERE table_schema = DATABASE() AND table_name = 'sf_supplier_witness_plan' AND column_name = 'notice_work_days'),
  'ALTER TABLE `sf_supplier_witness_plan` CHANGE COLUMN `notice_days` `notice_work_days` int unsigned NOT NULL DEFAULT 0 COMMENT ''提前通知天数''',
  'SELECT 1'
);
PREPARE sf_swp_notice_days_stmt FROM @sf_swp_notice_days_sql;
EXECUTE sf_swp_notice_days_stmt;
DEALLOCATE PREPARE sf_swp_notice_days_stmt;

CREATE TABLE IF NOT EXISTS sf_supplier_witness_plan_log (
  log_id bigint NOT NULL AUTO_INCREMENT,
  plan_id bigint NOT NULL,
  action_type tinyint unsigned NOT NULL COMMENT '动作（0新建 1修改 2下达 3确认 4退回 5下发通知单 6通知单提交 7见证完成 8通知单失效 9删除 10导入新增 11导入更新 12复制新增）',
  before_status tinyint unsigned DEFAULT NULL COMMENT '操作前计划状态',
  after_status tinyint unsigned DEFAULT NULL COMMENT '操作后计划状态',
  plan_version int unsigned NOT NULL COMMENT '操作时计划内容版本',
  opinion varchar(500) NOT NULL DEFAULT '',
  notice_id bigint DEFAULT NULL,
  notice_version int unsigned DEFAULT NULL COMMENT '关联通知版本',
  operator_user_id bigint DEFAULT NULL,
  operator_name varchar(64) NOT NULL DEFAULT '',
  create_time datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (log_id),
  KEY idx_sf_swp_log_plan (plan_id, log_id),
  KEY idx_sf_swp_log_notice (notice_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='供方见证计划不可变操作日志';

SET @has_supplier_plan_id := (SELECT COUNT(*) FROM information_schema.columns
  WHERE table_schema = DATABASE() AND table_name = 'sf_witness_notice' AND column_name = 'supplier_plan_id');
SET @sql := IF(@has_supplier_plan_id = 0,
  'ALTER TABLE sf_witness_notice ADD COLUMN supplier_plan_id bigint DEFAULT NULL COMMENT ''供方见证计划ID'' AFTER internal_plan_id',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has_supplier_plan_version := (SELECT COUNT(*) FROM information_schema.columns
  WHERE table_schema = DATABASE() AND table_name = 'sf_witness_notice' AND column_name = 'supplier_plan_version');
SET @sql := IF(@has_supplier_plan_version = 0,
  'ALTER TABLE sf_witness_notice ADD COLUMN supplier_plan_version int unsigned DEFAULT NULL COMMENT ''供方计划内容版本快照'' AFTER supplier_plan_id',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has_supplier_plan_index := (SELECT COUNT(*) FROM information_schema.statistics
  WHERE table_schema = DATABASE() AND table_name = 'sf_witness_notice' AND index_name = 'idx_sf_notice_supplier_plan');
SET @sql := IF(@has_supplier_plan_index = 0,
  'ALTER TABLE sf_witness_notice ADD INDEX idx_sf_notice_supplier_plan (supplier_plan_id, del_flag, status)',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has_notice_source_check := (SELECT COUNT(*) FROM information_schema.table_constraints
  WHERE table_schema = DATABASE() AND table_name = 'sf_witness_notice'
    AND constraint_name = 'ck_sf_notice_single_plan_source' AND constraint_type = 'CHECK');
SET @sql := IF(@has_notice_source_check = 0,
  'ALTER TABLE sf_witness_notice ADD CONSTRAINT ck_sf_notice_single_plan_source CHECK (internal_plan_id IS NULL OR supplier_plan_id IS NULL)',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @supplier_menu_id := (SELECT menu_id FROM sys_menu WHERE perms = 'planManagement:supplierWitnessPlan:list' LIMIT 1);
-- 优先放在厂内见证计划同一父级；没有厂内菜单时再寻找“计划管理”目录，最终回退到根目录。
SET @plan_management_parent_id := (
  SELECT parent_id FROM sys_menu
  WHERE perms = 'planManagement:internalWitnessPlan:list'
  LIMIT 1
);
SET @plan_management_parent_id := IFNULL(@plan_management_parent_id, (
  SELECT menu_id FROM sys_menu
  WHERE menu_type = 'M' AND (path = 'planManagement' OR menu_name = '计划管理')
  LIMIT 1
));
SET @plan_management_parent_id := IFNULL(@plan_management_parent_id, 0);
SET @next_menu_id := (SELECT COALESCE(MAX(menu_id), 0) + 1 FROM sys_menu);
INSERT INTO sys_menu(menu_id, menu_name, parent_id, order_num, path, component, query, route_name,
  is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
SELECT @next_menu_id, '供方见证计划', @plan_management_parent_id, 7, 'supplier-witness-plan', 'planManagement/supplierWitnessPlan/index', '',
  'SupplierWitnessPlan', 1, 0, 'C', '0', '0', 'planManagement:supplierWitnessPlan:list', 'form',
  'admin', SYSDATE(), '', NULL, '供方见证计划独立台账'
WHERE @supplier_menu_id IS NULL;
SET @supplier_menu_id := (SELECT menu_id FROM sys_menu WHERE perms = 'planManagement:supplierWitnessPlan:list' LIMIT 1);
UPDATE sys_menu SET menu_name='供方见证计划', parent_id=@plan_management_parent_id, order_num=7,
  path='supplier-witness-plan', component='planManagement/supplierWitnessPlan/index', query='',
  route_name='SupplierWitnessPlan', is_frame=1, is_cache=0, menu_type='C', visible='0', status='0',
  perms='planManagement:supplierWitnessPlan:list', icon='form',
  update_by='admin', update_time=SYSDATE(), remark='供方见证计划独立台账'
WHERE menu_id=@supplier_menu_id;

-- 供方计划直接读取自己的工序/见证点业务字典；两个字典必须同时存在，避免形成单边引用。
SET @supplier_process_dict_id := (
  SELECT MIN(dict_id) FROM sf_dict_type
  WHERE dict_type='customer_witness_process' AND status='0' AND del_flag='0'
);
SET @supplier_witness_point_dict_id := (
  SELECT MIN(dict_id) FROM sf_dict_type
  WHERE dict_type='customer_witness_point' AND status='0' AND del_flag='0'
);
SELECT @supplier_menu_id AS supplier_menu_id,
       @supplier_process_dict_id AS supplier_process_dict_id,
       @supplier_witness_point_dict_id AS supplier_witness_point_dict_id;

CREATE TEMPORARY TABLE IF NOT EXISTS tmp_supplier_plan_dict_ref_guard (
  guard_id tinyint NOT NULL PRIMARY KEY,
  menu_id bigint NOT NULL,
  process_dict_id bigint NOT NULL,
  witness_point_dict_id bigint NOT NULL
);
TRUNCATE TABLE tmp_supplier_plan_dict_ref_guard;
INSERT INTO tmp_supplier_plan_dict_ref_guard(
  guard_id, menu_id, process_dict_id, witness_point_dict_id
)
VALUES(1, @supplier_menu_id, @supplier_process_dict_id, @supplier_witness_point_dict_id);

INSERT INTO sf_dict_ref(dict_id, menu_id, create_by, create_time)
SELECT process_dict_id, menu_id, 'admin', SYSDATE()
FROM tmp_supplier_plan_dict_ref_guard guard_row
WHERE NOT EXISTS (
  SELECT 1 FROM sf_dict_ref ref_row
  WHERE ref_row.dict_id=guard_row.process_dict_id AND ref_row.menu_id=guard_row.menu_id
);
INSERT INTO sf_dict_ref(dict_id, menu_id, create_by, create_time)
SELECT witness_point_dict_id, menu_id, 'admin', SYSDATE()
FROM tmp_supplier_plan_dict_ref_guard guard_row
WHERE NOT EXISTS (
  SELECT 1 FROM sf_dict_ref ref_row
  WHERE ref_row.dict_id=guard_row.witness_point_dict_id AND ref_row.menu_id=guard_row.menu_id
);
DROP TEMPORARY TABLE IF EXISTS tmp_supplier_plan_dict_ref_guard;

SET @next_menu_id := (SELECT COALESCE(MAX(menu_id), 0) + 1 FROM sys_menu);
INSERT INTO sys_menu(menu_id,menu_name,parent_id,order_num,path,component,query,route_name,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time,update_by,update_time,remark)
SELECT @next_menu_id,'供方见证计划查看',@supplier_menu_id,1,'#','','','',1,0,'F','0','0','planManagement:supplierWitnessPlan:query','#','admin',SYSDATE(),'',NULL,'' WHERE NOT EXISTS(SELECT 1 FROM sys_menu WHERE perms='planManagement:supplierWitnessPlan:query');
SET @next_menu_id := (SELECT COALESCE(MAX(menu_id), 0) + 1 FROM sys_menu);
INSERT INTO sys_menu(menu_id,menu_name,parent_id,order_num,path,component,query,route_name,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time,update_by,update_time,remark)
SELECT @next_menu_id,'供方见证计划新增',@supplier_menu_id,2,'#','','','',1,0,'F','0','0','planManagement:supplierWitnessPlan:add','#','admin',SYSDATE(),'',NULL,'' WHERE NOT EXISTS(SELECT 1 FROM sys_menu WHERE perms='planManagement:supplierWitnessPlan:add');
SET @next_menu_id := (SELECT COALESCE(MAX(menu_id), 0) + 1 FROM sys_menu);
INSERT INTO sys_menu(menu_id,menu_name,parent_id,order_num,path,component,query,route_name,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time,update_by,update_time,remark)
SELECT @next_menu_id,'供方见证计划修改',@supplier_menu_id,3,'#','','','',1,0,'F','0','0','planManagement:supplierWitnessPlan:edit','#','admin',SYSDATE(),'',NULL,'' WHERE NOT EXISTS(SELECT 1 FROM sys_menu WHERE perms='planManagement:supplierWitnessPlan:edit');
SET @next_menu_id := (SELECT COALESCE(MAX(menu_id), 0) + 1 FROM sys_menu);
INSERT INTO sys_menu(menu_id,menu_name,parent_id,order_num,path,component,query,route_name,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time,update_by,update_time,remark)
SELECT @next_menu_id,'供方见证计划删除',@supplier_menu_id,4,'#','','','',1,0,'F','0','0','planManagement:supplierWitnessPlan:remove','#','admin',SYSDATE(),'',NULL,'' WHERE NOT EXISTS(SELECT 1 FROM sys_menu WHERE perms='planManagement:supplierWitnessPlan:remove');
SET @next_menu_id := (SELECT COALESCE(MAX(menu_id), 0) + 1 FROM sys_menu);
INSERT INTO sys_menu(menu_id,menu_name,parent_id,order_num,path,component,query,route_name,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time,update_by,update_time,remark)
SELECT @next_menu_id,'供方见证计划复制',@supplier_menu_id,5,'#','','','',1,0,'F','0','0','planManagement:supplierWitnessPlan:copy','#','admin',SYSDATE(),'',NULL,'' WHERE NOT EXISTS(SELECT 1 FROM sys_menu WHERE perms='planManagement:supplierWitnessPlan:copy');
SET @next_menu_id := (SELECT COALESCE(MAX(menu_id), 0) + 1 FROM sys_menu);
INSERT INTO sys_menu(menu_id,menu_name,parent_id,order_num,path,component,query,route_name,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time,update_by,update_time,remark)
SELECT @next_menu_id,'供方见证计划导入',@supplier_menu_id,6,'#','','','',1,0,'F','0','0','planManagement:supplierWitnessPlan:import','#','admin',SYSDATE(),'',NULL,'' WHERE NOT EXISTS(SELECT 1 FROM sys_menu WHERE perms='planManagement:supplierWitnessPlan:import');
SET @next_menu_id := (SELECT COALESCE(MAX(menu_id), 0) + 1 FROM sys_menu);
INSERT INTO sys_menu(menu_id,menu_name,parent_id,order_num,path,component,query,route_name,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time,update_by,update_time,remark)
SELECT @next_menu_id,'供方见证计划导出',@supplier_menu_id,7,'#','','','',1,0,'F','0','0','planManagement:supplierWitnessPlan:export','#','admin',SYSDATE(),'',NULL,'' WHERE NOT EXISTS(SELECT 1 FROM sys_menu WHERE perms='planManagement:supplierWitnessPlan:export');
SET @next_menu_id := (SELECT COALESCE(MAX(menu_id), 0) + 1 FROM sys_menu);
INSERT INTO sys_menu(menu_id,menu_name,parent_id,order_num,path,component,query,route_name,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time,update_by,update_time,remark)
SELECT @next_menu_id,'供方见证计划下达',@supplier_menu_id,8,'#','','','',1,0,'F','0','0','planManagement:supplierWitnessPlan:issue','#','admin',SYSDATE(),'',NULL,'' WHERE NOT EXISTS(SELECT 1 FROM sys_menu WHERE perms='planManagement:supplierWitnessPlan:issue');
SET @next_menu_id := (SELECT COALESCE(MAX(menu_id), 0) + 1 FROM sys_menu);
INSERT INTO sys_menu(menu_id,menu_name,parent_id,order_num,path,component,query,route_name,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time,update_by,update_time,remark)
SELECT @next_menu_id,'供方见证计划确认',@supplier_menu_id,9,'#','','','',1,0,'F','0','0','planManagement:supplierWitnessPlan:confirm','#','admin',SYSDATE(),'',NULL,'' WHERE NOT EXISTS(SELECT 1 FROM sys_menu WHERE perms='planManagement:supplierWitnessPlan:confirm');
SET @next_menu_id := (SELECT COALESCE(MAX(menu_id), 0) + 1 FROM sys_menu);
INSERT INTO sys_menu(menu_id,menu_name,parent_id,order_num,path,component,query,route_name,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time,update_by,update_time,remark)
SELECT @next_menu_id,'供方见证计划退回',@supplier_menu_id,10,'#','','','',1,0,'F','0','0','planManagement:supplierWitnessPlan:reject','#','admin',SYSDATE(),'',NULL,'' WHERE NOT EXISTS(SELECT 1 FROM sys_menu WHERE perms='planManagement:supplierWitnessPlan:reject');
SET @next_menu_id := (SELECT COALESCE(MAX(menu_id), 0) + 1 FROM sys_menu);
INSERT INTO sys_menu(menu_id,menu_name,parent_id,order_num,path,component,query,route_name,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time,update_by,update_time,remark)
SELECT @next_menu_id,'供方见证计划下发通知单',@supplier_menu_id,11,'#','','','',1,0,'F','0','0','planManagement:supplierWitnessPlan:notice','#','admin',SYSDATE(),'',NULL,'' WHERE NOT EXISTS(SELECT 1 FROM sys_menu WHERE perms='planManagement:supplierWitnessPlan:notice');

-- 重复执行时同步修正历史上已存在但父菜单、顺序或名称不正确的按钮权限。
UPDATE sys_menu
SET parent_id = @supplier_menu_id,
    menu_name = CASE perms
      WHEN 'planManagement:supplierWitnessPlan:query' THEN '供方见证计划查看'
      WHEN 'planManagement:supplierWitnessPlan:add' THEN '供方见证计划新增'
      WHEN 'planManagement:supplierWitnessPlan:edit' THEN '供方见证计划修改'
      WHEN 'planManagement:supplierWitnessPlan:remove' THEN '供方见证计划删除'
      WHEN 'planManagement:supplierWitnessPlan:copy' THEN '供方见证计划复制'
      WHEN 'planManagement:supplierWitnessPlan:import' THEN '供方见证计划导入'
      WHEN 'planManagement:supplierWitnessPlan:export' THEN '供方见证计划导出'
      WHEN 'planManagement:supplierWitnessPlan:issue' THEN '供方见证计划下达'
      WHEN 'planManagement:supplierWitnessPlan:confirm' THEN '供方见证计划确认'
      WHEN 'planManagement:supplierWitnessPlan:reject' THEN '供方见证计划退回'
      WHEN 'planManagement:supplierWitnessPlan:notice' THEN '供方见证计划下发通知单'
      ELSE menu_name
    END,
    order_num = CASE perms
      WHEN 'planManagement:supplierWitnessPlan:query' THEN 1
      WHEN 'planManagement:supplierWitnessPlan:add' THEN 2
      WHEN 'planManagement:supplierWitnessPlan:edit' THEN 3
      WHEN 'planManagement:supplierWitnessPlan:remove' THEN 4
      WHEN 'planManagement:supplierWitnessPlan:copy' THEN 5
      WHEN 'planManagement:supplierWitnessPlan:import' THEN 6
      WHEN 'planManagement:supplierWitnessPlan:export' THEN 7
      WHEN 'planManagement:supplierWitnessPlan:issue' THEN 8
      WHEN 'planManagement:supplierWitnessPlan:confirm' THEN 9
      WHEN 'planManagement:supplierWitnessPlan:reject' THEN 10
      WHEN 'planManagement:supplierWitnessPlan:notice' THEN 11
      ELSE order_num
    END,
    path = '#', component = '', query = '', route_name = '',
    is_frame = 1, is_cache = 0, menu_type = 'F', visible = '0', status = '0', icon = '#',
    update_by = 'admin', update_time = SYSDATE()
WHERE perms IN (
  'planManagement:supplierWitnessPlan:query',
  'planManagement:supplierWitnessPlan:add',
  'planManagement:supplierWitnessPlan:edit',
  'planManagement:supplierWitnessPlan:remove',
  'planManagement:supplierWitnessPlan:copy',
  'planManagement:supplierWitnessPlan:import',
  'planManagement:supplierWitnessPlan:export',
  'planManagement:supplierWitnessPlan:issue',
  'planManagement:supplierWitnessPlan:confirm',
  'planManagement:supplierWitnessPlan:reject',
  'planManagement:supplierWitnessPlan:notice'
);

-- 仅给超级管理员初始化完整权限；其他账号通过角色管理按菜单和按钮权限显式授权。
SET @admin_role_id := (
  SELECT role_id FROM sys_role
  WHERE role_key = 'admin' AND del_flag = '0'
  ORDER BY role_id
  LIMIT 1
);
INSERT IGNORE INTO sys_role_menu(role_id, menu_id)
SELECT @admin_role_id, menu_id FROM sys_menu
WHERE @admin_role_id IS NOT NULL
  AND (menu_id = @supplier_menu_id OR perms LIKE 'planManagement:supplierWitnessPlan:%');

COMMIT;

-- 部署后在真实数据量执行：
-- EXPLAIN SELECT plan_id FROM sf_supplier_witness_plan
-- WHERE del_flag='0' AND plan_status=2 ORDER BY plan_id DESC LIMIT 0,20;

-- 部署核对：应返回1个页面菜单和11个按钮权限。
SELECT menu_id, menu_name, parent_id, order_num, menu_type, perms, component
FROM sys_menu
WHERE menu_id = @supplier_menu_id OR parent_id = @supplier_menu_id
ORDER BY menu_type, order_num, menu_id;

-- 字典核对：两个类型的 supplier_ref_count 均应为1。
SELECT dict_type.dict_type, dict_type.dict_id,
       SUM(CASE WHEN dict_ref.menu_id=@supplier_menu_id THEN 1 ELSE 0 END) AS supplier_ref_count,
       (SELECT COUNT(*) FROM sf_dict_data dict_data
        WHERE dict_data.dict_id=dict_type.dict_id AND dict_data.status='0' AND dict_data.del_flag='0') AS enabled_option_count
FROM sf_dict_type dict_type
LEFT JOIN sf_dict_ref dict_ref ON dict_ref.dict_id=dict_type.dict_id
WHERE dict_type.dict_type IN ('customer_witness_process', 'customer_witness_point')
  AND dict_type.status='0' AND dict_type.del_flag='0'
GROUP BY dict_type.dict_type, dict_type.dict_id
ORDER BY dict_type.dict_type;

-- 回滚边界：仅删除供方见证计划菜单与这两个业务字典的引用，不删除字典类型或字典项。
-- DELETE dict_ref FROM sf_dict_ref dict_ref
-- INNER JOIN sf_dict_type dict_type ON dict_type.dict_id=dict_ref.dict_id
-- WHERE dict_ref.menu_id=@supplier_menu_id
--   AND dict_type.dict_type IN ('customer_witness_process', 'customer_witness_point');
