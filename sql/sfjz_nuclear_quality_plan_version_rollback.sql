-- 本脚本一次性执行；若部署期间手工变更过结构，应先核对现状，不可盲目重跑。
-- 停止应用写入，并同时回退前后端代码后执行。保留所有业务记录和附件。
-- 已产生的版本暂时成为独立计划；关系先备份，重新启用时需按备份恢复，不能推断关系。
create table if not exists sf_nqp_version_link_backup (
  plan_id bigint primary key, version_root_id bigint, previous_plan_id bigint, next_plan_id bigint
);
insert into sf_nqp_version_link_backup(plan_id,version_root_id,previous_plan_id,next_plan_id)
select plan_id,version_root_id,previous_plan_id,next_plan_id from sf_nuclear_quality_plan where version_root_id is not null
on duplicate key update version_root_id=values(version_root_id),previous_plan_id=values(previous_plan_id),next_plan_id=values(next_plan_id);

start transaction;
delete rm from sys_role_menu rm join sys_menu m on m.menu_id=rm.menu_id
where m.perms='planManagement:nuclearQualityPlan:upgrade';
delete from sys_menu where perms='planManagement:nuclearQualityPlan:upgrade';
-- 保留已恢复的复制菜单；若缺失才按备份恢复，角色关系按权限点映射到当前菜单 ID。
insert into sys_menu(menu_id,menu_name,parent_id,order_num,path,component,`query`,route_name,is_frame,is_cache,menu_type,visible,status,del_flag,perms,icon,create_by,create_time,update_by,update_time,remark)
select b.menu_id,b.menu_name,b.parent_id,b.order_num,b.path,b.component,b.`query`,b.route_name,b.is_frame,b.is_cache,b.menu_type,b.visible,b.status,b.del_flag,b.perms,b.icon,b.create_by,b.create_time,b.update_by,b.update_time,b.remark
from sf_nqp_copy_menu_backup b
where b.perms='planManagement:nuclearQualityPlan:copy'
  and not exists(select 1 from sys_menu m where m.perms='planManagement:nuclearQualityPlan:copy' and m.del_flag='0');
insert ignore into sys_role_menu(role_id,menu_id)
select b.role_id,m.menu_id
from sf_nqp_copy_role_menu_backup b
join sys_menu m on m.perms='planManagement:nuclearQualityPlan:copy' and m.del_flag='0';
commit;

alter table sf_nuclear_quality_plan
  drop index uk_nqp_previous, drop index uk_nqp_next, drop index uk_nqp_revision, drop index idx_nqp_latest,
  drop column version_root_id, drop column previous_plan_id, drop column next_plan_id;
