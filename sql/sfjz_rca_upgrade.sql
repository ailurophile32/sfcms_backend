-- RCA 报告主表、菜单、表单编码和五业务节点流程升级。
create table if not exists sf_rca_report (
  report_id bigint not null auto_increment comment 'RCA报告ID', report_no varchar(64) not null comment '报告编号',
  source_plan_id bigint default null comment '来源厂内见证计划ID', project_name varchar(200) default null comment '项目名称',
  job_no varchar(100) default null comment '制造工号', component_name varchar(200) default null comment '部组件名称',
  product_type varchar(100) default null comment '产品类型', issue_category tinyint default null comment '问题归类：0质量 1技术 2管理 3其他',
  issue_level tinyint default null comment '问题等级：0一般 1重要', has_ncr tinyint default null comment '是否有NCR：0否 1是',
  ncr_no varchar(100) default null comment 'NCR编号', work_contact_id bigint default null comment '工作联系单ID',
  work_contact_no varchar(64) default null comment '工作联系单编号快照', compiler_user_id bigint not null comment '编制人用户ID',
  compiler_user_name varchar(100) not null comment '编制人名称快照', compile_date date not null comment '编制日期',
  problem_description varchar(2000) default null comment '问题描述', process_dict_id bigint default null comment '工序字典项ID',
  process_name varchar(100) default null comment '工序名称快照', witness_point_dict_id bigint default null comment '见证点字典项ID',
  witness_point_name varchar(100) default null comment '见证点名称快照', status tinyint not null default 0 comment '业务状态：0草稿 1处理中 2已关闭 3异常终止',
  stage tinyint not null default 0 comment '阶段：0问题登记 1组织原因分析 2原因审核 3责任判定与纠正措施 4关闭验证 5完成',
  workflow_instance_id bigint default null comment '通用流程实例ID', form_json json default null comment '分阶段表单JSON',
  attachment_json json default null comment '附件JSON', del_flag varchar(20) not null default '0' comment '删除标记：0未删除，删除后写入本行自增主键值',
  create_by varchar(64) default '' comment '创建者', create_time datetime default null comment '创建时间',
  update_by varchar(64) default '' comment '更新者', update_time datetime default null comment '更新时间',
  remark varchar(500) default null comment '备注', primary key (report_id), unique key uk_rca_report_no (report_no, del_flag),
  key idx_rca_project (project_name), key idx_rca_status_stage (status, stage), key idx_rca_compile_date (compile_date),
  key idx_rca_compiler (compiler_user_id), key idx_rca_source_plan (source_plan_id), key idx_rca_work_contact (work_contact_id),
  key idx_rca_workflow_instance (workflow_instance_id)
) engine=InnoDB default charset=utf8mb4 comment='RCA报告';

set @rca_menu_id := 156;
create temporary table if not exists tmp_rca_role_ids (role_id bigint not null primary key);
truncate table tmp_rca_role_ids;
-- RCA 当前仅向启用的管理员角色开放；不要沿用历史错误菜单的角色授权。
insert ignore into tmp_rca_role_ids(role_id)
select role_id from sys_role where role_key='admin' and status='0' and del_flag='0';

insert into sys_menu(menu_id, menu_name, parent_id, order_num, path, component, query, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
values(@rca_menu_id, 'RCA', 0, 4, 'rca', 'planManagement/rca/index', null, 1, 0, 'C', '0', '0', 'planManagement:rca:list', 'form', 'admin', sysdate(), 'RCA报告业务页')
on duplicate key update menu_name=values(menu_name),parent_id=values(parent_id),order_num=values(order_num),path=values(path),
  component=values(component),query=values(query),is_frame=values(is_frame),is_cache=values(is_cache),menu_type=values(menu_type),
  visible=values(visible),status=values(status),perms=values(perms),icon=values(icon),update_by='admin',update_time=sysdate(),remark=values(remark);

-- RCA 远程字典接口按菜单拥有/引用关系过滤；部署时必须同步建立两类跨菜单字典引用。
set @rca_plan_process_dict_id := (
  select min(dict_id) from sf_dict_type where dict_type='plan_process' and status='0'
);
set @rca_witness_point_dict_id := (
  select min(dict_id) from sf_dict_type where dict_type='witness_point' and status='0'
);
insert into sf_dict_ref(dict_id,menu_id,create_by,create_time)
select @rca_plan_process_dict_id,@rca_menu_id,'admin',sysdate()
where @rca_plan_process_dict_id is not null
  and not exists(
    select 1 from sf_dict_ref where dict_id=@rca_plan_process_dict_id and menu_id=@rca_menu_id
  );
insert into sf_dict_ref(dict_id,menu_id,create_by,create_time)
select @rca_witness_point_dict_id,@rca_menu_id,'admin',sysdate()
where @rca_witness_point_dict_id is not null
  and not exists(
    select 1 from sf_dict_ref where dict_id=@rca_witness_point_dict_id and menu_id=@rca_menu_id
  );

-- 历史库可能存在重复权限；保留最小 menu_id，将其余重复项停用并清空权限字符串，避免运行时重复授权。
create temporary table if not exists tmp_rca_duplicate_menu_ids (menu_id bigint not null primary key);
truncate table tmp_rca_duplicate_menu_ids;
insert ignore into tmp_rca_duplicate_menu_ids(menu_id)
select m.menu_id
from sys_menu m
inner join (
  select perms,min(menu_id) keep_menu_id
  from sys_menu
  where perms in ('planManagement:rca:query','planManagement:rca:add','planManagement:rca:edit','planManagement:rca:remove','planManagement:rca:import','planManagement:rca:export','planManagement:rca:copy')
  group by perms
) keep_item on keep_item.perms=m.perms and keep_item.keep_menu_id<>m.menu_id;
delete rm from sys_role_menu rm inner join tmp_rca_duplicate_menu_ids d on d.menu_id=rm.menu_id;
update sys_menu m inner join tmp_rca_duplicate_menu_ids d on d.menu_id=m.menu_id
set m.perms='',m.visible='1',m.status='1',m.update_by='admin',m.update_time=sysdate(),
    m.remark=concat_ws('；',nullif(m.remark,''),'RCA重复按钮权限已停用');

select coalesce(max(menu_id),0) into @rca_next_btn_id from sys_menu;
insert into sys_menu(menu_id,menu_name,parent_id,order_num,path,component,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time)
select @rca_next_btn_id:=@rca_next_btn_id+1,'RCA查询',@rca_menu_id,1,'#','',1,0,'F','0','0','planManagement:rca:query','#','admin',sysdate() where not exists(select 1 from sys_menu where perms='planManagement:rca:query');
insert into sys_menu(menu_id,menu_name,parent_id,order_num,path,component,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time)
select @rca_next_btn_id:=@rca_next_btn_id+1,'RCA新增',@rca_menu_id,2,'#','',1,0,'F','0','0','planManagement:rca:add','#','admin',sysdate() where not exists(select 1 from sys_menu where perms='planManagement:rca:add');
insert into sys_menu(menu_id,menu_name,parent_id,order_num,path,component,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time)
select @rca_next_btn_id:=@rca_next_btn_id+1,'RCA修改',@rca_menu_id,3,'#','',1,0,'F','0','0','planManagement:rca:edit','#','admin',sysdate() where not exists(select 1 from sys_menu where perms='planManagement:rca:edit');
insert into sys_menu(menu_id,menu_name,parent_id,order_num,path,component,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time)
select @rca_next_btn_id:=@rca_next_btn_id+1,'RCA删除',@rca_menu_id,4,'#','',1,0,'F','0','0','planManagement:rca:remove','#','admin',sysdate() where not exists(select 1 from sys_menu where perms='planManagement:rca:remove');
insert into sys_menu(menu_id,menu_name,parent_id,order_num,path,component,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time)
select @rca_next_btn_id:=@rca_next_btn_id+1,'RCA导入',@rca_menu_id,5,'#','',1,0,'F','0','0','planManagement:rca:import','#','admin',sysdate() where not exists(select 1 from sys_menu where perms='planManagement:rca:import');
insert into sys_menu(menu_id,menu_name,parent_id,order_num,path,component,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time)
select @rca_next_btn_id:=@rca_next_btn_id+1,'RCA导出',@rca_menu_id,6,'#','',1,0,'F','0','0','planManagement:rca:export','#','admin',sysdate() where not exists(select 1 from sys_menu where perms='planManagement:rca:export');
insert into sys_menu(menu_id,menu_name,parent_id,order_num,path,component,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time)
select @rca_next_btn_id:=@rca_next_btn_id+1,'RCA复制',@rca_menu_id,7,'#','',1,0,'F','0','0','planManagement:rca:copy','#','admin',sysdate() where not exists(select 1 from sys_menu where perms='planManagement:rca:copy');
update sys_menu set
  menu_name=case perms
    when 'planManagement:rca:query' then 'RCA查询'
    when 'planManagement:rca:add' then 'RCA新增'
    when 'planManagement:rca:edit' then 'RCA修改'
    when 'planManagement:rca:remove' then 'RCA删除'
    when 'planManagement:rca:import' then 'RCA导入'
    when 'planManagement:rca:export' then 'RCA导出'
    when 'planManagement:rca:copy' then 'RCA复制'
  end,
  order_num=case perms
    when 'planManagement:rca:query' then 1
    when 'planManagement:rca:add' then 2
    when 'planManagement:rca:edit' then 3
    when 'planManagement:rca:remove' then 4
    when 'planManagement:rca:import' then 5
    when 'planManagement:rca:export' then 6
    when 'planManagement:rca:copy' then 7
  end,
  parent_id=@rca_menu_id,menu_type='F',visible='0',status='0',path='#',component='',icon='#',update_by='admin',update_time=sysdate()
where perms in ('planManagement:rca:query','planManagement:rca:add','planManagement:rca:edit','planManagement:rca:remove','planManagement:rca:import','planManagement:rca:export','planManagement:rca:copy');

-- sys_role_menu 没有逻辑删除字段；先撤销 RCA 菜单及按钮的全部旧授权，再只授予管理员角色。
delete rm from sys_role_menu rm
inner join sys_menu m on m.menu_id=rm.menu_id
where m.menu_id=@rca_menu_id
   or m.perms in ('planManagement:rca:query','planManagement:rca:add','planManagement:rca:edit','planManagement:rca:remove','planManagement:rca:import','planManagement:rca:export','planManagement:rca:copy');
insert ignore into sys_role_menu(role_id,menu_id) select role_id,@rca_menu_id from tmp_rca_role_ids;
insert ignore into sys_role_menu(role_id,menu_id)
select r.role_id,m.menu_id from tmp_rca_role_ids r cross join sys_menu m
where m.parent_id=@rca_menu_id and m.menu_type='F'
  and m.perms in ('planManagement:rca:query','planManagement:rca:add','planManagement:rca:edit','planManagement:rca:remove','planManagement:rca:import','planManagement:rca:export','planManagement:rca:copy');

update sys_form_code set rule_name='RCA报告编号',form_type=3,prefix='RCA',status='0',update_by='admin',update_time=sysdate() where rule_code='RCA_CODE';

set @rca_config_json := '{"sections":[{"key":"problem","name":"问题登记","required":true},{"key":"analysis","name":"组织原因分析","required":true},{"key":"cause_review","name":"原因审核","required":true},{"key":"duty_measure","name":"责任判定与纠正措施","required":true},{"key":"close_verify","name":"关闭验证","required":true}],"nodes":[{"nodeCode":"PROBLEM","name":"问题登记","type":0,"role":"监造工程师","operatorStrategy":"role","sectionKeys":["problem"],"actions":["submit","withdraw","transfer","communicate","upload","cc"],"allowReject":false,"signMode":0,"deadlineDays":0,"submitButtonText":"提交至组织原因分析"},{"nodeCode":"ANALYSIS","name":"组织原因分析","type":0,"role":"监造专员","operatorStrategy":"role","sectionKeys":["analysis"],"actions":["submit","withdraw","transfer","communicate","upload","cc"],"allowReject":false,"signMode":1,"deadlineDays":7,"submitButtonText":"提交至原因审核"},{"nodeCode":"CAUSE_REVIEW","name":"原因审核","type":1,"role":"监造专员","operatorStrategy":"role","sectionKeys":["cause_review"],"actions":["submit","reject","transfer","communicate","cc"],"allowReject":true,"signMode":0,"deadlineDays":3,"submitButtonText":"提交至责任判定与纠正措施"},{"nodeCode":"DUTY_MEASURE","name":"责任判定与纠正措施","type":0,"role":"监造专员","operatorStrategy":"role","sectionKeys":["duty_measure"],"actions":["submit","withdraw","transfer","communicate","cc"],"allowReject":false,"signMode":1,"deadlineDays":14,"submitButtonText":"提交至关闭验证"},{"nodeCode":"CLOSE_VERIFY","name":"关闭验证","type":0,"role":"监造专员","operatorStrategy":"role","sectionKeys":["close_verify"],"actions":["submit","reject","communicate","print","cc","close"],"allowReject":true,"signMode":0,"deadlineDays":3,"submitButtonText":"提交"},{"nodeCode":"COMPLETED","name":"完成","type":3,"role":"系统","sectionKeys":[],"actions":[],"allowReject":false,"deadlineDays":0}],"areaQualityMap":[]}';
select min(u.user_id) into @rca_operator_user_id
from sys_user u inner join sys_user_role ur on ur.user_id=u.user_id
inner join tmp_rca_role_ids rr on rr.role_id=ur.role_id
where u.del_flag='0' and u.status='0' and u.active_flag='Y';
set @rca_config_json := json_set(@rca_config_json,
  '$.nodes[0].operatorUserIds',json_array(@rca_operator_user_id),'$.nodes[1].operatorUserIds',json_array(@rca_operator_user_id),
  '$.nodes[2].operatorUserIds',json_array(@rca_operator_user_id),'$.nodes[3].operatorUserIds',json_array(@rca_operator_user_id),
  '$.nodes[4].operatorUserIds',json_array(@rca_operator_user_id));
set @rca_config_status := if(@rca_operator_user_id is null,1,0);
set @rca_config_fingerprint := concat('v2.1:rca-five-node-hold-v1:',coalesce(@rca_operator_user_id,'none'));
update sys_workflow_config set flow_name='RCA处理流程',form_type=@rca_menu_id,form_key=3,version='v2.1',
  manager_user_id=@rca_operator_user_id,config_json=@rca_config_json,config_fingerprint=@rca_config_fingerprint,
  status=@rca_config_status,del_flag='0',update_by='admin',update_time=sysdate(),
  remark=if(@rca_operator_user_id is null,'未找到可用稳定办理人，流程已停用','五业务节点流程已启用；历史实例快照保持不变')
-- 已发布流程由配置管理维护；重跑初始化脚本不得回退版本、办理人或发布指纹。
where flow_code='WF_RCA'
  and not exists(select 1 from sys_workflow_config_snapshot s
                 where s.config_id=sys_workflow_config.config_id);
insert into sys_workflow_config(flow_code,flow_name,form_type,form_key,version,manager_user_id,config_json,config_fingerprint,status,create_by,create_time,remark,del_flag)
select 'WF_RCA','RCA处理流程',@rca_menu_id,3,'v2.1',@rca_operator_user_id,@rca_config_json,@rca_config_fingerprint,@rca_config_status,'admin',sysdate(),
       if(@rca_operator_user_id is null,'未找到可用稳定办理人，流程已停用','五业务节点流程已启用'),'0'
where not exists(select 1 from sys_workflow_config where flow_code='WF_RCA');
