-- 前向修复核电质量计划按钮权限：保留复制原授权，升版统一使用 edit 权限。
-- 兼容已执行旧升版脚本的环境；旧脚本在删除复制权限前会备份菜单行和角色关联。
-- 先执行版本关联升级脚本；无并发菜单维护时运行本脚本。
create table if not exists sf_nqp_copy_menu_backup like sys_menu;
create table if not exists sf_nqp_copy_role_menu_backup like sys_role_menu;

insert ignore into sf_nqp_copy_menu_backup(
  menu_id,menu_name,parent_id,order_num,path,component,`query`,route_name,is_frame,is_cache,
  menu_type,visible,status,del_flag,perms,icon,create_by,create_time,update_by,update_time,remark
)
select menu_id,menu_name,parent_id,order_num,path,component,`query`,route_name,is_frame,is_cache,
       menu_type,visible,status,del_flag,perms,icon,create_by,create_time,update_by,update_time,remark
from sys_menu where perms='planManagement:nuclearQualityPlan:copy';
insert ignore into sf_nqp_copy_role_menu_backup(role_id,menu_id)
select rm.role_id,rm.menu_id from sys_role_menu rm
join sys_menu m on m.menu_id=rm.menu_id
where m.perms='planManagement:nuclearQualityPlan:copy';

-- 若旧脚本已删菜单，恢复菜单时分配当前最大 ID + 1，再按权限点恢复原角色关系。
set @copy_menu_id = (select coalesce(max(menu_id),0)+1 from sys_menu);
start transaction;
insert into sys_menu(
  menu_id,menu_name,parent_id,order_num,path,component,`query`,route_name,is_frame,is_cache,
  menu_type,visible,status,del_flag,perms,icon,create_by,create_time,update_by,update_time,remark
)
select @copy_menu_id,b.menu_name,b.parent_id,b.order_num,b.path,b.component,b.`query`,b.route_name,
       b.is_frame,b.is_cache,b.menu_type,b.visible,b.status,b.del_flag,b.perms,b.icon,b.create_by,
       b.create_time,b.update_by,b.update_time,b.remark
from sf_nqp_copy_menu_backup b
where b.perms='planManagement:nuclearQualityPlan:copy'
  and not exists(select 1 from sys_menu m where m.perms='planManagement:nuclearQualityPlan:copy' and m.del_flag='0')
order by b.menu_id
limit 1;

insert ignore into sys_role_menu(role_id,menu_id)
select b.role_id,m.menu_id
from sf_nqp_copy_role_menu_backup b
join sys_menu m on m.perms='planManagement:nuclearQualityPlan:copy' and m.del_flag='0';

delete rm from sys_role_menu rm
join sys_menu m on m.menu_id=rm.menu_id
where m.perms='planManagement:nuclearQualityPlan:upgrade';
delete from sys_menu where perms='planManagement:nuclearQualityPlan:upgrade';
commit;

select count(*) as active_copy_permission_count
from sys_menu where perms='planManagement:nuclearQualityPlan:copy' and del_flag='0';
select count(*) as restored_copy_role_count
from sys_role_menu rm join sys_menu m on m.menu_id=rm.menu_id
where m.perms='planManagement:nuclearQualityPlan:copy' and m.del_flag='0';
select count(*) as obsolete_upgrade_permission_count
from sys_menu where perms='planManagement:nuclearQualityPlan:upgrade' and del_flag='0';
