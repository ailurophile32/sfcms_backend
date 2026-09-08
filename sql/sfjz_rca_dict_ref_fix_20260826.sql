-- RCA 菜单远程字典引用修复。执行前确认菜单 156 以及两个启用字典已存在。
set @rca_menu_id := 156;
set @rca_existing_menu_id := (
  select menu_id from sys_menu where menu_id=@rca_menu_id limit 1
);
set @rca_plan_process_dict_id := (
  select min(dict_id) from sf_dict_type where dict_type='plan_process' and status='0'
);
set @rca_witness_point_dict_id := (
  select min(dict_id) from sf_dict_type where dict_type='witness_point' and status='0'
);

-- 预检：任一 dict_id 为空时不要继续部署，先补齐或启用对应字典类型。
select @rca_menu_id as rca_menu_id,
       @rca_plan_process_dict_id as plan_process_dict_id,
       @rca_witness_point_dict_id as witness_point_dict_id;

-- 非空门禁确保菜单和两个启用字典必须同时存在；失败后门禁表为空，后续语句不会形成单边引用。
create temporary table if not exists tmp_rca_dict_ref_guard (
  guard_id tinyint not null primary key,
  menu_id bigint not null,
  plan_process_dict_id bigint not null,
  witness_point_dict_id bigint not null
);
truncate table tmp_rca_dict_ref_guard;
insert into tmp_rca_dict_ref_guard(
  guard_id,menu_id,plan_process_dict_id,witness_point_dict_id
)
values(
  1,@rca_existing_menu_id,@rca_plan_process_dict_id,@rca_witness_point_dict_id
);

-- 幂等建立 RCA 对跨菜单业务字典的引用，不复制字典项，也不放宽接口权限过滤。
insert into sf_dict_ref(dict_id,menu_id,create_by,create_time)
select g.plan_process_dict_id,g.menu_id,'admin',sysdate()
from tmp_rca_dict_ref_guard g
where g.guard_id=1
  and not exists(
    select 1 from sf_dict_ref where dict_id=g.plan_process_dict_id and menu_id=g.menu_id
  );
insert into sf_dict_ref(dict_id,menu_id,create_by,create_time)
select g.witness_point_dict_id,g.menu_id,'admin',sysdate()
from tmp_rca_dict_ref_guard g
where g.guard_id=1
  and not exists(
    select 1 from sf_dict_ref where dict_id=g.witness_point_dict_id and menu_id=g.menu_id
  );

-- 验证：两行 rca_ref_count 均应为 1；当前数据基线的 enabled_option_count 分别为 65、118。
select t.dict_type,
       t.dict_id,
       sum(case when r.menu_id=@rca_menu_id then 1 else 0 end) as rca_ref_count,
       (select count(*) from sf_dict_data d where d.dict_id=t.dict_id and d.status='0') as enabled_option_count
from sf_dict_type t
left join sf_dict_ref r on r.dict_id=t.dict_id
where t.dict_type in ('plan_process','witness_point') and t.status='0'
group by t.dict_type,t.dict_id
order by t.dict_type;

drop temporary table if exists tmp_rca_dict_ref_guard;

-- 回滚边界：仅删除 RCA 菜单与这两个字典类型的引用，不删除字典类型或字典项。
-- delete r
-- from sf_dict_ref r
-- inner join sf_dict_type t on t.dict_id=r.dict_id
-- where r.menu_id=156 and t.dict_type in ('plan_process','witness_point');
