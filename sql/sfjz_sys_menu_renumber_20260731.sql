set names utf8mb4;

-- sys_menu 编号统一迁移：
-- 1 保持不变；其余菜单按当前 menu_id 升序重排为 100,101,102...
-- 执行前请停止后端写入流量。脚本会保留本次涉及表的备份表。

create table if not exists sys_menu_backup_20260731 as select * from sys_menu;
create table if not exists sys_role_menu_backup_20260731 as select * from sys_role_menu;
create table if not exists sf_dict_type_backup_20260731 as select * from sf_dict_type;
create table if not exists sf_dict_ref_backup_20260731 as select * from sf_dict_ref;
create table if not exists sys_workflow_config_backup_20260731 as select * from sys_workflow_config;
create table if not exists sys_workflow_config_snapshot_backup_20260731 as select * from sys_workflow_config_snapshot;
create table if not exists sys_workflow_instance_backup_20260731 as select * from sys_workflow_instance;

drop temporary table if exists tmp_sys_menu_id_map;
create temporary table tmp_sys_menu_id_map (
  old_id bigint not null primary key,
  new_id bigint not null unique,
  menu_name varchar(50) not null,
  perms varchar(100) default null,
  component varchar(255) default null
) engine = memory;

insert into tmp_sys_menu_id_map(old_id, new_id, menu_name, perms, component)
select menu_id,
       case when menu_id = 1 then 1 else 98 + row_number() over (order by menu_id) end,
       menu_name,
       perms,
       component
from sys_menu;

drop temporary table if exists tmp_business_form_menu_map;
create temporary table tmp_business_form_menu_map (
  form_key tinyint unsigned not null primary key,
  old_menu_id bigint not null,
  new_menu_id bigint not null
) engine = memory;

insert into tmp_business_form_menu_map(form_key, old_menu_id, new_menu_id)
select 0, old_id, new_id from tmp_sys_menu_id_map where perms = 'planManagement:nuclearQualityPlan:list';
insert into tmp_business_form_menu_map(form_key, old_menu_id, new_menu_id)
select 1, old_id, new_id from tmp_sys_menu_id_map where perms = 'workContact:internalContact:list';
insert into tmp_business_form_menu_map(form_key, old_menu_id, new_menu_id)
select 2, old_id, new_id from tmp_sys_menu_id_map where old_id = 2012;
insert into tmp_business_form_menu_map(form_key, old_menu_id, new_menu_id)
select 3, old_id, new_id from tmp_sys_menu_id_map where old_id = 2013;
insert into tmp_business_form_menu_map(form_key, old_menu_id, new_menu_id)
select 4, old_id, new_id from tmp_sys_menu_id_map where component = 'planManagement/witnessNotice/index';
insert into tmp_business_form_menu_map(form_key, old_menu_id, new_menu_id)
select 5, old_id, new_id from tmp_sys_menu_id_map where perms = 'planManagement:internalWitnessPlan:list';
insert into tmp_business_form_menu_map(form_key, old_menu_id, new_menu_id)
select 6, old_id, new_id from tmp_sys_menu_id_map where perms = 'planManagement:cnncQualityPlanChange:list';

start transaction;

update sys_menu m
join tmp_sys_menu_id_map map on map.old_id = m.menu_id
set m.menu_id = -map.new_id;

update sys_menu m
join tmp_sys_menu_id_map map on map.old_id = m.parent_id
set m.parent_id = -map.new_id;

update sys_role_menu rm
join tmp_sys_menu_id_map map on map.old_id = rm.menu_id
set rm.menu_id = -map.new_id;

update sf_dict_type dt
join tmp_sys_menu_id_map map on map.old_id = dt.menu_id
set dt.menu_id = -map.new_id;

update sf_dict_ref dr
join tmp_sys_menu_id_map map on map.old_id = dr.menu_id
set dr.menu_id = -map.new_id;

update sys_workflow_config wc
join tmp_business_form_menu_map map on map.form_key = wc.form_key
set wc.form_type = -map.new_menu_id;

update sys_workflow_config wc
join tmp_sys_menu_id_map map on map.old_id = wc.form_type
set wc.form_type = -map.new_id
where wc.form_type > 0;

update sys_workflow_config_snapshot ws
join tmp_business_form_menu_map map on map.form_key = ws.form_key
set ws.form_type = -map.new_menu_id;

update sys_workflow_config_snapshot ws
join tmp_sys_menu_id_map map on map.old_id = ws.form_type
set ws.form_type = -map.new_id
where ws.form_type > 0;

update sys_workflow_instance wi
join tmp_business_form_menu_map map on map.form_key = wi.form_key
set wi.form_type = -map.new_menu_id;

update sys_workflow_instance wi
join tmp_sys_menu_id_map map on map.old_id = wi.form_type
set wi.form_type = -map.new_id
where wi.form_type > 0;

update sys_menu set menu_id = -menu_id where menu_id < 0;
update sys_menu set parent_id = -parent_id where parent_id < 0;
update sys_role_menu set menu_id = -menu_id where menu_id < 0;
update sf_dict_type set menu_id = -menu_id where menu_id < 0;
update sf_dict_ref set menu_id = -menu_id where menu_id < 0;
update sys_workflow_config set form_type = -form_type where form_type < 0;
update sys_workflow_config_snapshot set form_type = -form_type where form_type < 0;
update sys_workflow_instance set form_type = -form_type where form_type < 0;

set @next_menu_id := (select max(menu_id) + 1 from sys_menu);
set @ddl := concat('alter table sys_menu auto_increment = ', @next_menu_id);
prepare stmt from @ddl;
execute stmt;
deallocate prepare stmt;

commit;

drop table if exists sys_menu_rebuild_20260731;
create table sys_menu_rebuild_20260731 like sys_menu;
alter table sys_menu_rebuild_20260731 auto_increment = 1;
insert into sys_menu_rebuild_20260731 select * from sys_menu order by menu_id;
alter table sys_menu_rebuild_20260731 auto_increment = 236;
drop table if exists sys_menu_auto_increment_old_20260731;
rename table sys_menu to sys_menu_auto_increment_old_20260731, sys_menu_rebuild_20260731 to sys_menu;

select 'sys_menu_count' as check_item, count(*) as check_value from sys_menu
union all select 'sys_menu_min_id', min(menu_id) from sys_menu
union all select 'sys_menu_max_id', max(menu_id) from sys_menu
union all select 'expected_menu_count', 137
union all select 'expected_max_id', 235
union all select 'expected_next_insert_id', 236;

select 'sys_menu.parent_id_orphans' as check_item, count(*) as check_value
from sys_menu child
left join sys_menu parent on child.parent_id = parent.menu_id
where child.parent_id <> 0 and parent.menu_id is null
union all
select 'sys_role_menu.menu_id_orphans', count(*)
from sys_role_menu rm
left join sys_menu m on rm.menu_id = m.menu_id
where m.menu_id is null
union all
select 'sf_dict_type.menu_id_orphans', count(*)
from sf_dict_type dt
left join sys_menu m on dt.menu_id = m.menu_id
where dt.menu_id is not null and m.menu_id is null
union all
select 'sf_dict_ref.menu_id_orphans', count(*)
from sf_dict_ref dr
left join sys_menu m on dr.menu_id = m.menu_id
where dr.menu_id is not null and m.menu_id is null
union all
select 'sys_workflow_config.form_type_orphans', count(*)
from sys_workflow_config wc
left join sys_menu m on wc.form_type = m.menu_id
where m.menu_id is null
union all
select 'sys_workflow_config_snapshot.form_type_orphans', count(*)
from sys_workflow_config_snapshot ws
left join sys_menu m on ws.form_type = m.menu_id
where m.menu_id is null
union all
select 'sys_workflow_instance.form_type_orphans', count(*)
from sys_workflow_instance wi
left join sys_menu m on wi.form_type = m.menu_id
where m.menu_id is null;
