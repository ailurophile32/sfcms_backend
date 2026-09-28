-- 核电质量计划升版：先执行本脚本，再部署前后端；MySQL 8。
-- MySQL DDL 隐式提交，结构与权限为两个部署阶段；权限阶段失败可重跑，或停写后执行配套回滚。
-- 仅新增显式关联，不推断或迁移原复制副本。权限备份表保留至不再需要回滚。
set @schema_name = database();
set @ddl = if((select count(*) from information_schema.columns where table_schema=@schema_name
  and table_name='sf_nuclear_quality_plan' and column_name='version_root_id')=0,
  'alter table sf_nuclear_quality_plan add column version_root_id bigint null comment ''版本系列根ID'', add column previous_plan_id bigint null comment ''前序版本ID'', add column next_plan_id bigint null comment ''后继版本ID'', add unique key uk_nqp_previous(previous_plan_id), add unique key uk_nqp_next(next_plan_id), add unique key uk_nqp_revision(version_root_id,revision), add key idx_nqp_latest(del_flag,next_plan_id,plan_id)',
  'select 1');
prepare statement from @ddl;
execute statement;
deallocate prepare statement;

create table if not exists sf_nqp_copy_menu_backup like sys_menu;
create table if not exists sf_nqp_copy_role_menu_backup like sys_role_menu;
start transaction;
insert ignore into sf_nqp_copy_menu_backup(menu_id,menu_name,parent_id,order_num,path,component,`query`,route_name,is_frame,is_cache,menu_type,visible,status,del_flag,perms,icon,create_by,create_time,update_by,update_time,remark) select menu_id,menu_name,parent_id,order_num,path,component,`query`,route_name,is_frame,is_cache,menu_type,visible,status,del_flag,perms,icon,create_by,create_time,update_by,update_time,remark from sys_menu where perms='planManagement:nuclearQualityPlan:copy';
insert ignore into sf_nqp_copy_role_menu_backup(role_id,menu_id)
select rm.role_id,rm.menu_id from sys_role_menu rm join sys_menu m on m.menu_id=rm.menu_id
where m.perms='planManagement:nuclearQualityPlan:copy';

set @upgrade_menu_id = (select coalesce(max(menu_id),0)+1 from sys_menu);
insert into sys_menu(menu_id,menu_name,parent_id,order_num,path,menu_type,visible,status,perms,create_by,create_time)
select @upgrade_menu_id,'核电质量计划升版',m.parent_id,7,'#','F','0','0',
       'planManagement:nuclearQualityPlan:upgrade','admin',now()
from sys_menu m where m.perms='planManagement:nuclearQualityPlan:query' and m.del_flag='0'
  and not exists(select 1 from sys_menu u where u.perms='planManagement:nuclearQualityPlan:upgrade')
limit 1;
-- 独立授权，不复制任何原角色授权。按权限精确删除废弃按钮和绑定，不删除角色。
delete rm from sys_role_menu rm join sys_menu m on m.menu_id=rm.menu_id
where m.perms='planManagement:nuclearQualityPlan:copy';
delete from sys_menu where perms='planManagement:nuclearQualityPlan:copy';
commit;
