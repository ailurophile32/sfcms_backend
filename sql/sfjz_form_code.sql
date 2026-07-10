-- 表单编码规则
create table if not exists sys_form_code (
  rule_id bigint not null auto_increment comment '规则ID',
  rule_code varchar(32) not null comment '规则编码',
  rule_name varchar(100) not null comment '规则名称',
  form_type tinyint unsigned not null comment '表单类型（0核电质量计划 1工作联系单 2质量监督放行 3RCA 4见证通知管理 5厂内见证计划）',
  template varchar(255) not null comment '编码模板',
  prefix varchar(50) default '' comment '固定前缀',
  seq_length int not null default 4 comment '流水号位数',
  reset_cycle varchar(20) not null default '不重置' comment '重置周期',
  start_seq bigint not null default 1 comment '起始流水号',
  current_seq bigint not null default 1 comment '下一流水号',
  current_period varchar(20) not null default 'NONE' comment '当前周期',
  legacy_enabled char(1) not null default 'N' comment '是否兼容历史 Y/N',
  legacy_template varchar(255) default '' comment '历史编码模板',
  status char(1) not null default '0' comment '状态 0启用 1停用',
  del_flag char(1) not null default '0' comment '删除标志 0存在 2删除',
  create_by varchar(64) default '' comment '创建者',
  create_time datetime comment '创建时间',
  update_by varchar(64) default '' comment '更新者',
  update_time datetime comment '更新时间',
  remark varchar(500) default '' comment '备注',
  primary key (rule_id),
  unique key uk_sys_form_code_rule_code (rule_code),
  key idx_sys_form_code_type_status (form_type, status, del_flag)
) engine=innodb auto_increment=100 comment='表单编码规则表';

insert into sys_dict_type(dict_name, dict_type, status, create_by, create_time, remark)
select '表单编码表单类型', 'sys_form_code_type', '0', 'admin', sysdate(), '表单编码支持的业务表单类型'
where not exists (select 1 from sys_dict_type where dict_type = 'sys_form_code_type');

insert into sys_dict_data values(300, 1, '质量监装放行', '2', 'sys_form_code_type', '', 'primary', 'Y', '0', 'admin', sysdate(), '', null, '质量监装放行')
on duplicate key update dict_label = values(dict_label), dict_value = values(dict_value), status = values(status);
insert into sys_dict_data values(301, 2, '工作联系单', '1', 'sys_form_code_type', '', 'primary', 'N', '0', 'admin', sysdate(), '', null, '工作联系单')
on duplicate key update dict_label = values(dict_label), dict_value = values(dict_value), status = values(status);
insert into sys_dict_data values(302, 3, '见证通知管理', '4', 'sys_form_code_type', '', 'primary', 'N', '0', 'admin', sysdate(), '', null, '见证通知管理')
on duplicate key update dict_label = values(dict_label), dict_value = values(dict_value), status = values(status);
insert into sys_dict_data values(303, 4, '核电质量计划', '0', 'sys_form_code_type', '', 'primary', 'N', '0', 'admin', sysdate(), '', null, '核电质量计划')
on duplicate key update dict_label = values(dict_label), dict_value = values(dict_value), status = values(status);
insert into sys_dict_data values(304, 5, 'RCA', '3', 'sys_form_code_type', '', 'primary', 'N', '0', 'admin', sysdate(), '', null, 'RCA')
on duplicate key update dict_label = values(dict_label), dict_value = values(dict_value), status = values(status);
insert into sys_dict_data values(305, 6, '厂内见证计划', '5', 'sys_form_code_type', '', 'primary', 'N', '0', 'admin', sysdate(), '', null, '厂内见证计划')
on duplicate key update dict_label = values(dict_label), dict_value = values(dict_value), status = values(status);

update sys_form_code
set form_type = case cast(form_type as char)
  when 'quality_release' then 2 when '质量监督放行' then 2 when '质量监装放行' then 2
  when 'work_contact' then 1 when '工作联系单' then 1
  when 'witness_notice' then 4 when '见证通知管理' then 4
  when 'nuclear_quality_plan' then 0 when '核电质量计划' then 0
  when 'rca' then 3 when 'RCA' then 3
  when 'internal_witness_plan' then 5 when '厂内见证计划' then 5
  else form_type end;

insert into sys_form_code(rule_code, rule_name, form_type, template, prefix, seq_length, reset_cycle, start_seq, current_seq, current_period, legacy_enabled, legacy_template, status, del_flag, create_by, create_time, remark)
values('QMJZ_CODE', '质量监装放行编号', 2, '{PREFIX}-{SEQ:3}', 'QMJZ', 3, '不重置', 1, 2, 'NONE', 'N', '', '0', '0', 'admin', sysdate(), '对应演示单号 QMJZ-621-001')
on duplicate key update rule_name = values(rule_name), form_type = values(form_type);
insert into sys_form_code(rule_code, rule_name, form_type, template, prefix, seq_length, reset_cycle, start_seq, current_seq, current_period, legacy_enabled, legacy_template, status, del_flag, create_by, create_time, remark)
values('GZLX_CODE', '工作联系单编号', 1, '{PREFIX}-{YYYY}-{MM}{DD}-{SEQ:3}', 'GZLX', 3, '每日', 1, 2, date_format(sysdate(), '%Y%m%d'), 'N', '', '0', '0', 'admin', sysdate(), '对应演示单号 GZLX-2026-0501-001')
on duplicate key update rule_name = values(rule_name), form_type = values(form_type);
insert into sys_form_code(rule_code, rule_name, form_type, template, prefix, seq_length, reset_cycle, start_seq, current_seq, current_period, legacy_enabled, legacy_template, status, del_flag, create_by, create_time, remark)
values('JZTZ_CODE', '见证通知编号', 4, '{PREFIX}-{YYYY}-{SEQ:3}', 'JZTZ', 3, '每年', 1, 8, date_format(sysdate(), '%Y'), 'N', '', '0', '0', 'admin', sysdate(), '对应演示单号 JZTZ-2026-007')
on duplicate key update rule_name = values(rule_name), form_type = values(form_type);
insert into sys_form_code(rule_code, rule_name, form_type, template, prefix, seq_length, reset_cycle, start_seq, current_seq, current_period, legacy_enabled, legacy_template, status, del_flag, create_by, create_time, remark)
values('HDQP_CODE', '核电质量计划编号', 0, '{PREFIX}-{YYYY}-{SEQ:4}', 'HDQP', 4, '每年', 1, 1, date_format(sysdate(), '%Y'), 'N', '', '0', '0', 'admin', sysdate(), '系统内流水编码；正式文件号按厂内质量计划编号维护')
on duplicate key update rule_name = values(rule_name), form_type = values(form_type);
insert into sys_form_code(rule_code, rule_name, form_type, template, prefix, seq_length, reset_cycle, start_seq, current_seq, current_period, legacy_enabled, legacy_template, status, del_flag, create_by, create_time, remark)
values('RCA_CODE', 'RCA 报告编号', 3, '{PREFIX}-GEN-{SEQ:3}', 'RCA', 3, '不重置', 1, 2, 'NONE', 'N', '', '0', '0', 'admin', sysdate(), '对应演示单号 RCA-GEN-001')
on duplicate key update rule_name = values(rule_name), form_type = values(form_type);

delete from sys_role_menu where menu_id in (106, 1030, 1031, 1032, 1033);
delete from sys_menu where menu_id in (106, 1030, 1031, 1032, 1033);

insert into sys_menu values('118', '编码管理', '1', '7', 'form-code', 'system/FormCode/index', '', '', 1, 0, 'C', '0', '0', 'system:formCode:list', 'dict', 'admin', sysdate(), '', null, '编码管理菜单')
on duplicate key update menu_name = values(menu_name), component = values(component), perms = values(perms);
insert into sys_menu values('1061', '编码管理查询', '118', '1', '#', '', '', '', 1, 0, 'F', '0', '0', 'system:formCode:query', '#', 'admin', sysdate(), '', null, '')
on duplicate key update menu_name = values(menu_name), perms = values(perms);
insert into sys_menu values('1062', '编码管理新增', '118', '2', '#', '', '', '', 1, 0, 'F', '0', '0', 'system:formCode:add', '#', 'admin', sysdate(), '', null, '')
on duplicate key update menu_name = values(menu_name), perms = values(perms);
insert into sys_menu values('1063', '编码管理修改', '118', '3', '#', '', '', '', 1, 0, 'F', '0', '0', 'system:formCode:edit', '#', 'admin', sysdate(), '', null, '')
on duplicate key update menu_name = values(menu_name), perms = values(perms);
insert into sys_menu values('1064', '编码管理删除', '118', '4', '#', '', '', '', 1, 0, 'F', '0', '0', 'system:formCode:remove', '#', 'admin', sysdate(), '', null, '')
on duplicate key update menu_name = values(menu_name), perms = values(perms);

insert ignore into sys_role_menu(role_id, menu_id)
select role_id, 118 from sys_role_menu where menu_id = 1;
insert ignore into sys_role_menu(role_id, menu_id)
select role_id, 1061 from sys_role_menu where menu_id = 1;
insert ignore into sys_role_menu(role_id, menu_id)
select role_id, 1062 from sys_role_menu where menu_id = 1;
insert ignore into sys_role_menu(role_id, menu_id)
select role_id, 1063 from sys_role_menu where menu_id = 1;
insert ignore into sys_role_menu(role_id, menu_id)
select role_id, 1064 from sys_role_menu where menu_id = 1;
