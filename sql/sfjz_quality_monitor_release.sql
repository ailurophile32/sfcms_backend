-- 质量监装放行业务表、菜单和按钮权限初始化。

create table if not exists sf_quality_monitor_release (
  release_id bigint not null auto_increment comment '质量监装放行ID',
  release_no varchar(64) not null comment '单据编号',
  project_name varchar(200) not null comment '项目名称',
  contract_no varchar(120) not null comment '合同号',
  purchase_package_no varchar(120) not null comment '采购包号',
  box_no varchar(120) not null comment '箱号',
  supplier varchar(200) not null comment '供应商',
  manufacturer varchar(200) not null comment '制造商',
  initiator varchar(100) not null comment '发起人',
  release_conclusion varchar(50) default null comment '放行结论',
  enable_monitor tinyint not null default 0 comment '是否开启监装放行：0否 1是',
  monitor_status tinyint not null default 0 comment '监装状态：0未开启 1办理中 2已关闭',
  status tinyint not null default 0 comment '业务状态：0草稿 1审批中 2质量放行已关闭 3监装中 4已归档 5异常终止',
  stage tinyint not null default 1 comment '业务阶段：1物流发起 2放行准备 3质量放行 4审批放行 5审批确认 6监装准备 7监装执行 8监装审批放行 9监装审批确认 10完成',
  workflow_instance_id bigint default null comment '通用流程实例ID',
  form_json json default null comment '节点表单JSON',
  attachment_json json default null comment '物流发起放行附件JSON',
  del_flag varchar(20) not null default '0' comment '删除标记：0未删除，删除后写入本行自增主键值',
  create_by varchar(64) default '' comment '创建者',
  create_time datetime default null comment '创建时间',
  update_by varchar(64) default '' comment '更新者',
  update_time datetime default null comment '更新时间',
  remark varchar(500) default null comment '备注',
  primary key (release_id),
  unique key uk_quality_monitor_release_no (release_no, del_flag),
  key idx_qmr_project (project_name),
  key idx_qmr_status (status),
  key idx_qmr_workflow_instance (workflow_instance_id)
) engine=InnoDB default charset=utf8mb4 comment='质量监装放行单';

set @quality_monitor_release_menu_id := 155;

insert into sys_menu(menu_id, menu_name, parent_id, order_num, path, component, query, is_frame, is_cache,
                     menu_type, visible, status, perms, icon, create_by, create_time, remark)
values(@quality_monitor_release_menu_id, '质量监装放行', 0, 3, 'quality-monitor-release',
       'planManagement/qualityMonitorRelease/index', null, 1, 0, 'C', '0', '0',
       'planManagement:qualityMonitorRelease:list', 'form', 'admin', sysdate(), '质量监装放行业务页')
on duplicate key update menu_name = values(menu_name),
                        path = values(path),
                        component = values(component),
                        menu_type = values(menu_type),
                        visible = values(visible),
                        status = values(status),
                        perms = values(perms),
                        icon = values(icon),
                        remark = values(remark),
                        update_by = 'admin',
                        update_time = sysdate();

-- 修复历史库中按钮权限已存在但父菜单、类型或状态异常，导致角色勾选后运行时权限缺失的问题。
set @qmr_query_menu_id := null;
select menu_id into @qmr_query_menu_id from sys_menu where perms = 'planManagement:qualityMonitorRelease:query' limit 1;
insert into sys_menu(menu_name, parent_id, order_num, path, component, is_frame, is_cache, menu_type,
                     visible, status, perms, icon, create_by, create_time)
select '质量监装放行查询', @quality_monitor_release_menu_id, 1, '#', '', 1, 0, 'F', '0', '0',
       'planManagement:qualityMonitorRelease:query', '#', 'admin', sysdate()
where @qmr_query_menu_id is null;
set @qmr_query_menu_id := coalesce(@qmr_query_menu_id, last_insert_id());
update sys_menu
set menu_name = '质量监装放行查询',
    parent_id = @quality_monitor_release_menu_id,
    order_num = 1,
    path = '#',
    component = '',
    menu_type = 'F',
    visible = '0',
    status = '0',
    icon = '#',
    update_by = 'admin',
    update_time = sysdate()
where menu_id = @qmr_query_menu_id;

set @qmr_add_menu_id := null;
select menu_id into @qmr_add_menu_id from sys_menu where perms = 'planManagement:qualityMonitorRelease:add' limit 1;
insert into sys_menu(menu_name, parent_id, order_num, path, component, is_frame, is_cache, menu_type,
                     visible, status, perms, icon, create_by, create_time)
select '质量监装放行新增', @quality_monitor_release_menu_id, 2, '#', '', 1, 0, 'F', '0', '0',
       'planManagement:qualityMonitorRelease:add', '#', 'admin', sysdate()
where @qmr_add_menu_id is null;
set @qmr_add_menu_id := coalesce(@qmr_add_menu_id, last_insert_id());
update sys_menu
set menu_name = '质量监装放行新增',
    parent_id = @quality_monitor_release_menu_id,
    order_num = 2,
    path = '#',
    component = '',
    menu_type = 'F',
    visible = '0',
    status = '0',
    icon = '#',
    update_by = 'admin',
    update_time = sysdate()
where menu_id = @qmr_add_menu_id;

set @qmr_edit_menu_id := null;
select menu_id into @qmr_edit_menu_id from sys_menu where perms = 'planManagement:qualityMonitorRelease:edit' limit 1;
insert into sys_menu(menu_name, parent_id, order_num, path, component, is_frame, is_cache, menu_type,
                     visible, status, perms, icon, create_by, create_time)
select '质量监装放行修改', @quality_monitor_release_menu_id, 3, '#', '', 1, 0, 'F', '0', '0',
       'planManagement:qualityMonitorRelease:edit', '#', 'admin', sysdate()
where @qmr_edit_menu_id is null;
set @qmr_edit_menu_id := coalesce(@qmr_edit_menu_id, last_insert_id());
update sys_menu
set menu_name = '质量监装放行修改',
    parent_id = @quality_monitor_release_menu_id,
    order_num = 3,
    path = '#',
    component = '',
    menu_type = 'F',
    visible = '0',
    status = '0',
    icon = '#',
    update_by = 'admin',
    update_time = sysdate()
where menu_id = @qmr_edit_menu_id;

set @qmr_remove_menu_id := null;
select menu_id into @qmr_remove_menu_id from sys_menu where perms = 'planManagement:qualityMonitorRelease:remove' limit 1;
insert into sys_menu(menu_name, parent_id, order_num, path, component, is_frame, is_cache, menu_type,
                     visible, status, perms, icon, create_by, create_time)
select '质量监装放行删除', @quality_monitor_release_menu_id, 4, '#', '', 1, 0, 'F', '0', '0',
       'planManagement:qualityMonitorRelease:remove', '#', 'admin', sysdate()
where @qmr_remove_menu_id is null;
set @qmr_remove_menu_id := coalesce(@qmr_remove_menu_id, last_insert_id());
update sys_menu
set menu_name = '质量监装放行删除',
    parent_id = @quality_monitor_release_menu_id,
    order_num = 4,
    path = '#',
    component = '',
    menu_type = 'F',
    visible = '0',
    status = '0',
    icon = '#',
    update_by = 'admin',
    update_time = sysdate()
where menu_id = @qmr_remove_menu_id;

set @qmr_export_menu_id := null;
select menu_id into @qmr_export_menu_id from sys_menu where perms = 'planManagement:qualityMonitorRelease:export' limit 1;
insert into sys_menu(menu_name, parent_id, order_num, path, component, is_frame, is_cache, menu_type,
                     visible, status, perms, icon, create_by, create_time)
select '质量监装放行导出', @quality_monitor_release_menu_id, 5, '#', '', 1, 0, 'F', '0', '0',
       'planManagement:qualityMonitorRelease:export', '#', 'admin', sysdate()
where @qmr_export_menu_id is null;
set @qmr_export_menu_id := coalesce(@qmr_export_menu_id, last_insert_id());
update sys_menu
set menu_name = '质量监装放行导出',
    parent_id = @quality_monitor_release_menu_id,
    order_num = 5,
    path = '#',
    component = '',
    menu_type = 'F',
    visible = '0',
    status = '0',
    icon = '#',
    update_by = 'admin',
    update_time = sysdate()
where menu_id = @qmr_export_menu_id;

set @qmr_import_menu_id := null;
select menu_id into @qmr_import_menu_id from sys_menu where perms = 'planManagement:qualityMonitorRelease:import' limit 1;
insert into sys_menu(menu_name, parent_id, order_num, path, component, is_frame, is_cache, menu_type,
                     visible, status, perms, icon, create_by, create_time)
select '质量监装放行导入', @quality_monitor_release_menu_id, 6, '#', '', 1, 0, 'F', '0', '0',
       'planManagement:qualityMonitorRelease:import', '#', 'admin', sysdate()
where @qmr_import_menu_id is null;
set @qmr_import_menu_id := coalesce(@qmr_import_menu_id, last_insert_id());
update sys_menu
set menu_name = '质量监装放行导入',
    parent_id = @quality_monitor_release_menu_id,
    order_num = 6,
    path = '#',
    component = '',
    menu_type = 'F',
    visible = '0',
    status = '0',
    icon = '#',
    update_by = 'admin',
    update_time = sysdate()
where menu_id = @qmr_import_menu_id;

set @qmr_copy_menu_id := null;
select menu_id into @qmr_copy_menu_id from sys_menu where perms = 'planManagement:qualityMonitorRelease:copy' limit 1;
insert into sys_menu(menu_name, parent_id, order_num, path, component, is_frame, is_cache, menu_type,
                     visible, status, perms, icon, create_by, create_time)
select '质量监装放行复制', @quality_monitor_release_menu_id, 7, '#', '', 1, 0, 'F', '0', '0',
       'planManagement:qualityMonitorRelease:copy', '#', 'admin', sysdate()
where @qmr_copy_menu_id is null;
set @qmr_copy_menu_id := coalesce(@qmr_copy_menu_id, last_insert_id());
update sys_menu
set menu_name = '质量监装放行复制',
    parent_id = @quality_monitor_release_menu_id,
    order_num = 7,
    path = '#',
    component = '',
    menu_type = 'F',
    visible = '0',
    status = '0',
    icon = '#',
    update_by = 'admin',
    update_time = sysdate()
where menu_id = @qmr_copy_menu_id;

update sys_workflow_config
set form_type = @quality_monitor_release_menu_id,
    form_key = 2,
    form_type_name = '质量监装放行',
    update_by = 'admin',
    update_time = sysdate()
where flow_code = 'WF_QMJZ';

update sys_form_code
set form_name = '质量监装放行编号',
    form_type = 2,
    prefix = 'QMJZ',
    status = '0',
    update_by = 'admin',
    update_time = sysdate()
where rule_code = 'QMJZ_CODE';
