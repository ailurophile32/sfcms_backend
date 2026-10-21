set names utf8mb4;

-- 回滚（按需手工执行，sys_workflow_instance 与原有任务历史不受影响）：
-- delete from sys_role_menu where menu_id in (select menu_id from sys_menu where perms = 'system:workflowLog:list');
-- update sys_menu set del_flag = cast(menu_id as char) where perms = 'system:workflowLog:list' and del_flag = '0';
-- drop table if exists sys_workflow_log;
-- alter table sys_workflow_config drop column manager_user_name, drop column manager_user_id;
-- alter table sys_workflow_config_snapshot drop column manager_user_name, drop column manager_user_id;
-- alter table sys_workflow_task drop index idx_workflow_task_notice,
--   drop column read_time, drop column read_status, drop column notify_time;

-- 流程配置
create table if not exists sys_workflow_config (
  config_id bigint not null auto_increment comment '流程配置ID',
  flow_code varchar(32) not null comment '流程编码',
  flow_name varchar(100) not null comment '流程名称',
  form_type bigint not null comment '关联菜单ID',
  form_key tinyint unsigned not null comment '业务表单编码（0核电质量计划 1工作联系单 2质量监督放行 3RCA 4见证通知管理 5厂内见证计划）',
  version varchar(32) not null comment '版本号',
  manager_user_id bigint null comment '流程管理员用户ID',
  manager_user_name varchar(100) not null default '' comment '流程管理员姓名快照',
  status tinyint unsigned not null default 1 comment '状态（0启用 1停用）',
  config_json longtext comment '流程运行配置JSON',
  config_fingerprint varchar(255) default '' comment '配置指纹',
  del_flag varchar(20) not null default '0' comment '删除标记：0未删除，删除后写入本行自增主键值',
  create_by varchar(64) default '' comment '创建者',
  create_time datetime comment '创建时间',
  update_by varchar(64) default '' comment '更新者',
  update_time datetime comment '更新时间',
  remark varchar(1000) default '' comment '备注',
  primary key (config_id),
  unique key uk_sys_workflow_config_flow_code (flow_code, del_flag),
  key idx_sys_workflow_config_form_status (form_key, status, del_flag)
) engine=innodb auto_increment=100 comment='流程配置表';

create table if not exists sys_workflow_instance (
  instance_id bigint not null auto_increment comment '流程实例ID',
  config_id bigint not null comment '流程配置ID',
  flow_code varchar(32) not null comment '流程编码',
  flow_name varchar(100) not null comment '流程名称',
  form_type bigint not null comment '关联菜单ID',
  form_key tinyint unsigned not null comment '业务表单编码（0核电质量计划 1工作联系单 2质量监督放行 3RCA 4见证通知管理 5厂内见证计划）',
  version varchar(32) not null comment '流程版本',
  business_id bigint not null comment '业务主键',
  business_no varchar(100) default '' comment '业务单号',
  current_node_index int not null default 0 comment '当前节点序号',
  current_node_code varchar(64) default '' comment '当前节点稳定编码',
  current_node_round int not null default 1 comment '当前节点办理轮次',
  current_node_name varchar(100) default '' comment '当前节点名称',
  current_node_type tinyint unsigned null default null comment '当前节点类型（0填报 1审批 2抄送 3结束）',
  current_node_role varchar(100) default '' comment '当前节点角色',
  current_assignee varchar(500) default '' comment '当前办理人编码快照',
  current_assignee_name varchar(500) default '' comment '当前办理人名称快照',
  current_action varchar(50) default '' comment '最近动作',
  instance_status tinyint unsigned not null default 0 comment '实例状态（0运行中 1已完成 2已拒绝 3异常终止 4已取消）',
  config_snapshot longtext comment '流程配置快照JSON',
  rollback_context_json longtext null comment '当前有效回退上下文JSON',
  del_flag varchar(20) not null default '0' comment '删除标记：0未删除，删除后写入本行自增主键值',
  create_by varchar(64) default '' comment '创建者',
  create_time datetime comment '创建时间',
  update_by varchar(64) default '' comment '更新者',
  update_time datetime comment '更新时间',
  remark varchar(500) default '' comment '备注',
  primary key (instance_id),
  unique key uk_sys_workflow_instance_business (form_key, business_id, del_flag),
  key idx_sys_workflow_instance_assignee (current_assignee, instance_status),
  key idx_sys_workflow_instance_flow (flow_code, version)
) engine=innodb auto_increment=100 comment='流程实例表';

create table if not exists sys_workflow_task (
  task_id bigint not null auto_increment comment '流程任务ID',
  instance_id bigint not null comment '流程实例ID',
  record_type tinyint unsigned not null default 0 comment '记录类型（0办理任务 1迁移基线 2通知：抄送或协填）',
  node_round int not null comment '节点办理轮次',
  node_index int not null comment '节点序号',
  node_code varchar(64) not null comment '节点稳定编码',
  node_name varchar(100) default '' comment '节点名称快照',
  sign_mode tinyint unsigned not null default 0 comment '节点模式（0或签 1会签）',
  assignee_user_id bigint comment '办理人用户ID',
  assignee_user_name varchar(100) default '' comment '办理人名称快照',
  assignee_role_id bigint comment '办理角色ID快照',
  assignee_role_name varchar(100) default '' comment '办理角色名称快照',
  task_status tinyint unsigned not null default 0 comment '任务状态（0待办 1已办 2已退回 3已取消）',
  action_code varchar(50) default '' comment '办理动作编码',
  notice_kind varchar(50) generated always as (case when record_type = 2 then coalesce(action_code, '') else '' end) stored comment '通知类型，区分同轮抄送和协填',
  opinion varchar(1000) default '' comment '独立办理意见',
  to_node_code varchar(64) default '' comment '流转目标节点编码',
  to_node_name varchar(100) default '' comment '流转目标节点名称快照',
  operate_time datetime comment '办理时间',
  notify_time datetime default null comment '待办通知时间',
  notify_status tinyint unsigned not null default 1 comment '0待激活 1已激活',
  read_status tinyint unsigned not null default 0 comment '通知阅读状态（0未读 1已读）',
  read_time datetime default null comment '通知阅读时间',
  form_key tinyint unsigned null comment '业务表单编码，冗余自流程实例用于待办统计',
  due_time datetime default null comment '逾期开始时间，按待办发出时间和节点办理时限派生',
  due_soon_time datetime default null comment '临期开始时间，按待办发出时间、节点办理时限和临期提前天数派生',
  deadline_remind_stage tinyint unsigned not null default 0 comment '0未临期 1临期 2逾期',
  remark varchar(500) default '' comment '备注',
  create_time datetime comment '创建时间',
  update_by varchar(64) default '' comment '更新者',
  update_time datetime comment '更新时间',
  del_flag varchar(20) not null default '0' comment '删除标记：0未删除，删除后写入本行自增主键值',
  primary key (task_id),
  unique key uk_sys_workflow_task_user (instance_id, node_round, record_type, assignee_user_id, notice_kind),
  key idx_sys_workflow_task_assignee (assignee_user_id, task_status, instance_id),
  key idx_sys_workflow_task_instance (instance_id, node_round, task_id),
  key idx_workflow_task_notice (assignee_user_id, task_status, read_status, notify_time),
  key idx_workflow_task_user_deadline (assignee_user_id, record_type, del_flag, task_status, notify_status, deadline_remind_stage, due_soon_time, due_time, task_id),
  key idx_workflow_task_refresh_due_soon (notify_status, task_status, record_type, del_flag, due_soon_time, due_time, task_id),
  key idx_workflow_task_refresh_due (notify_status, task_status, record_type, del_flag, due_time, task_id),
  key idx_workflow_task_summary_form_notify (assignee_user_id, record_type, del_flag, task_status, form_key, notify_time),
  key idx_workflow_task_summary_form_done (assignee_user_id, record_type, del_flag, task_status, form_key, operate_time),
  key idx_workflow_task_summary_due (assignee_user_id, record_type, del_flag, task_status, due_time)
) engine=innodb comment='流程节点用户任务与历史表';

create table if not exists sys_workflow_log (
  log_id bigint not null auto_increment comment '流程日志ID',
  instance_id bigint not null comment '流程实例ID',
  task_id bigint default null comment '关联流程任务ID，系统事件可为空',
  config_id bigint not null comment '流程配置ID快照',
  flow_code varchar(32) not null comment '流程编码快照',
  flow_name varchar(100) not null comment '流程名称快照',
  flow_version varchar(32) not null comment '流程版本快照',
  form_key tinyint unsigned not null comment '业务表单编码',
  business_id bigint not null comment '业务主键',
  business_no varchar(100) default '' comment '业务单号快照',
  node_round int not null comment '节点办理轮次',
  node_index int not null comment '处理节点序号',
  node_code varchar(64) not null comment '处理节点稳定编码',
  node_name varchar(100) default '' comment '处理节点名称快照',
  node_type tinyint unsigned default null comment '节点类型（0填报 1审批 2抄送 3结束）',
  to_node_code varchar(64) default '' comment '流转目标节点编码',
  to_node_name varchar(100) default '' comment '流转目标节点名称快照',
  operator_type tinyint unsigned not null default 0 comment '处理主体（0用户 1系统）',
  operator_user_id bigint default null comment '处理人用户ID',
  operator_user_name varchar(100) default '' comment '处理人名称快照',
  operator_role_id bigint default null comment '处理人角色ID快照',
  operator_role_name varchar(100) default '' comment '处理人角色名称快照',
  event_type smallint unsigned not null comment '处理事件（0发起 1提交 2审批 3退回 4撤回 5转办 6加签 7抄送 8沟通 9上传 10下载 11打印 12生成通知单 13关闭 14系统取消 15系统办结 16终止）',
  result_type tinyint unsigned not null comment '处理结果（0已处理 1已流转 2已退回 3已取消 4已办结 5异常终止）',
  process_content varchar(2000) default '' comment '处理内容或业务摘要',
  opinion varchar(1000) default '' comment '处理意见',
  detail_json longtext comment '业务扩展信息JSON，不保存整份业务表单快照',
  record_type tinyint unsigned not null default 0 comment '记录来源（0实时记录 1历史迁移）',
  operate_time datetime not null comment '处理时间',
  create_time datetime not null comment '日志入库时间',
  del_flag varchar(20) not null default '0' comment '删除标记：0未删除，删除后写入本行自增主键值',
  primary key (log_id),
  key idx_workflow_log_instance (instance_id, operate_time, log_id),
  key idx_workflow_log_business (form_key, business_id, operate_time),
  key idx_workflow_log_business_no (business_no, operate_time),
  key idx_workflow_log_operator (operator_user_id, operate_time),
  key idx_workflow_log_flow (flow_code, operate_time)
) engine=innodb comment='流程流转审计日志表';

-- 兼容已部署环境：逐字段、逐索引幂等补充待办通知能力。
set @ddl := if((select count(*) from information_schema.columns where table_schema = database() and table_name = 'sys_workflow_task' and column_name = 'notify_time') = 0,
  'alter table sys_workflow_task add column notify_time datetime default null comment ''待办通知时间'' after operate_time', 'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;
set @ddl := if((select count(*) from information_schema.columns where table_schema = database() and table_name = 'sys_workflow_task' and column_name = 'read_status') = 0,
  'alter table sys_workflow_task add column read_status tinyint unsigned not null default 0 comment ''通知阅读状态（0未读 1已读）'' after notify_time', 'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;
set @ddl := if((select count(*) from information_schema.columns where table_schema = database() and table_name = 'sys_workflow_task' and column_name = 'read_time') = 0,
  'alter table sys_workflow_task add column read_time datetime default null comment ''通知阅读时间'' after read_status', 'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;
set @ddl := if((select count(*) from information_schema.columns where table_schema = database() and table_name = 'sys_workflow_task' and column_name = 'form_key') = 0,
  'alter table sys_workflow_task add column form_key tinyint unsigned null comment ''业务表单编码，冗余自流程实例用于待办统计'' after read_time', 'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;
set @ddl := if((select count(*) from information_schema.columns where table_schema = database() and table_name = 'sys_workflow_task' and column_name = 'due_time') = 0,
  'alter table sys_workflow_task add column due_time datetime default null comment ''逾期开始时间，按待办发出时间和节点办理时限派生'' after form_key', 'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;
set @ddl := if((select count(*) from information_schema.columns where table_schema = database() and table_name = 'sys_workflow_task' and column_name = 'notify_status') = 0,
  'alter table sys_workflow_task add column notify_status tinyint unsigned not null default 1 comment ''0待激活 1已激活'' after notify_time', 'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;
set @ddl := if((select count(*) from information_schema.columns where table_schema = database() and table_name = 'sys_workflow_task' and column_name = 'due_soon_time') = 0,
  'alter table sys_workflow_task add column due_soon_time datetime default null comment ''临期开始时间，按待办发出时间、节点办理时限和临期提前天数派生'' after due_time', 'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;
set @ddl := if((select count(*) from information_schema.columns where table_schema = database() and table_name = 'sys_workflow_task' and column_name = 'deadline_remind_stage') = 0,
  'alter table sys_workflow_task add column deadline_remind_stage tinyint unsigned not null default 0 comment ''0未临期 1临期 2逾期'' after due_soon_time', 'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;
set @ddl := if((select count(*) from information_schema.statistics where table_schema = database() and table_name = 'sys_workflow_task' and index_name = 'idx_workflow_task_notice') = 0,
  'alter table sys_workflow_task add key idx_workflow_task_notice (assignee_user_id, task_status, read_status, notify_time)', 'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;
set @ddl := if((select count(*) from information_schema.columns where table_schema = database() and table_name = 'sys_workflow_task' and column_name in ('assignee_user_id','record_type','del_flag','task_status','notify_time','task_id')) = 6
  and (select count(*) from information_schema.statistics where table_schema = database() and table_name = 'sys_workflow_task' and index_name = 'idx_workflow_task_user_notice') = 0,
  'alter table sys_workflow_task add key idx_workflow_task_user_notice (assignee_user_id, record_type, del_flag, task_status, notify_time, task_id)', 'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;
set @ddl := if((select count(*) from information_schema.columns where table_schema = database() and table_name = 'sys_workflow_task' and column_name in ('assignee_user_id','record_type','del_flag','task_status','operate_time','task_id')) = 6
  and (select count(*) from information_schema.statistics where table_schema = database() and table_name = 'sys_workflow_task' and index_name = 'idx_workflow_task_user_done') = 0,
  'alter table sys_workflow_task add key idx_workflow_task_user_done (assignee_user_id, record_type, del_flag, task_status, operate_time, task_id)', 'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;
set @ddl := if((select count(*) from information_schema.columns where table_schema = database() and table_name = 'sys_workflow_task' and column_name in ('assignee_user_id','record_type','del_flag','task_status','form_key','notify_time')) = 6
  and (select count(*) from information_schema.statistics where table_schema = database() and table_name = 'sys_workflow_task' and index_name = 'idx_workflow_task_summary_form_notify') = 0,
  'alter table sys_workflow_task add key idx_workflow_task_summary_form_notify (assignee_user_id, record_type, del_flag, task_status, form_key, notify_time)', 'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;
set @ddl := if((select count(*) from information_schema.columns where table_schema = database() and table_name = 'sys_workflow_task' and column_name in ('assignee_user_id','record_type','del_flag','task_status','form_key','operate_time')) = 6
  and (select count(*) from information_schema.statistics where table_schema = database() and table_name = 'sys_workflow_task' and index_name = 'idx_workflow_task_summary_form_done') = 0,
  'alter table sys_workflow_task add key idx_workflow_task_summary_form_done (assignee_user_id, record_type, del_flag, task_status, form_key, operate_time)', 'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;
set @ddl := if((select count(*) from information_schema.columns where table_schema = database() and table_name = 'sys_workflow_task' and column_name in ('assignee_user_id','record_type','del_flag','task_status','due_time')) = 5
  and (select count(*) from information_schema.statistics where table_schema = database() and table_name = 'sys_workflow_task' and index_name = 'idx_workflow_task_summary_due') = 0,
  'alter table sys_workflow_task add key idx_workflow_task_summary_due (assignee_user_id, record_type, del_flag, task_status, due_time)', 'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;
set @ddl := if((select count(*) from information_schema.columns where table_schema = database() and table_name = 'sys_workflow_task' and column_name in ('assignee_user_id','record_type','del_flag','task_status','notify_status','deadline_remind_stage','due_soon_time','due_time','task_id')) = 9
  and (select count(*) from information_schema.statistics where table_schema = database() and table_name = 'sys_workflow_task' and index_name = 'idx_workflow_task_user_deadline') = 0,
  'alter table sys_workflow_task add key idx_workflow_task_user_deadline (assignee_user_id, record_type, del_flag, task_status, notify_status, deadline_remind_stage, due_soon_time, due_time, task_id)', 'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;
set @ddl := if((select count(*) from information_schema.columns where table_schema = database() and table_name = 'sys_workflow_task' and column_name in ('notify_status','task_status','record_type','del_flag','due_soon_time','due_time','task_id')) = 7
  and (select count(*) from information_schema.statistics where table_schema = database() and table_name = 'sys_workflow_task' and index_name = 'idx_workflow_task_refresh_due_soon') = 0,
  'alter table sys_workflow_task add key idx_workflow_task_refresh_due_soon (notify_status, task_status, record_type, del_flag, due_soon_time, due_time, task_id)', 'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;
set @ddl := if((select count(*) from information_schema.columns where table_schema = database() and table_name = 'sys_workflow_task' and column_name in ('notify_status','task_status','record_type','del_flag','due_time','task_id')) = 6
  and (select count(*) from information_schema.statistics where table_schema = database() and table_name = 'sys_workflow_task' and index_name = 'idx_workflow_task_refresh_due') = 0,
  'alter table sys_workflow_task add key idx_workflow_task_refresh_due (notify_status, task_status, record_type, del_flag, due_time, task_id)', 'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;

update sys_workflow_task set notify_time = create_time where notify_time is null;
-- 回填统计冗余字段，确保历史待办和已办也能命中工作台 summary 索引。
update sys_workflow_task t
join sys_workflow_instance i on i.instance_id = t.instance_id
set t.form_key = i.form_key
where t.form_key is null and i.form_key is not null;
update sys_workflow_task t
join sys_workflow_instance i on i.instance_id = t.instance_id
set t.due_time = case
    when coalesce(cast(nullif(json_unquote(json_extract(i.config_snapshot, concat('$.nodes[', t.node_index, '].deadlineDays'))), '') as unsigned), 0) > 0
    then timestamp(date_add(date(coalesce(t.notify_time, t.create_time)),
      interval cast(nullif(json_unquote(json_extract(i.config_snapshot, concat('$.nodes[', t.node_index, '].deadlineDays'))), '') as unsigned) + 1 day))
    else null
  end
where t.due_time is null and i.config_snapshot is not null;

update sys_workflow_task t
left join sys_notification_rule r on r.rule_code = 'TODO_DUE_SOON'
set t.due_soon_time = case
    when r.enabled_flag = 1 and coalesce(r.advance_days, 0) > 0
      and t.notify_time is not null and t.due_time is not null
    then case
      when r.advance_days >= greatest(datediff(date(t.due_time), date(t.notify_time)) - 1, 0)
      then t.notify_time
      else timestamp(date_sub(date(t.due_time), interval r.advance_days day))
    end
    else null
  end,
  t.deadline_remind_stage = case
    when t.due_time <= now() then 2
    when r.enabled_flag = 1 and coalesce(r.advance_days, 0) > 0
      and t.notify_time is not null and t.due_time is not null
      and case
        when r.advance_days >= greatest(datediff(date(t.due_time), date(t.notify_time)) - 1, 0)
        then t.notify_time
        else timestamp(date_sub(date(t.due_time), interval r.advance_days day))
      end <= now()
      and t.due_time > now()
    then 1
    else 0
  end
where t.record_type = 0 and t.task_status = 0 and coalesce(t.notify_status, 1) = 1
  and t.del_flag = '0' and t.due_time is not null;

alter table sys_workflow_task
  modify record_type tinyint unsigned not null default 0 comment '记录类型（0办理任务 1迁移基线 2通知：抄送或协填）',
  modify task_status tinyint unsigned not null default 0 comment '任务状态（0待办 1已办 2已退回 3已取消）';

-- 已有库先补生成列，再扩唯一键；按列和索引元数据判定，重复执行无副作用。
set @ddl := if((select count(*) from information_schema.columns where table_schema = database()
    and table_name = 'sys_workflow_task' and column_name = 'notice_kind') = 0,
  'alter table sys_workflow_task add column notice_kind varchar(50) generated always as (case when record_type = 2 then coalesce(action_code, '''') else '''' end) stored comment ''通知类型，区分同轮抄送和协填'' after action_code', 'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;
set @ddl := if((select count(*) from information_schema.statistics where table_schema = database()
    and table_name = 'sys_workflow_task' and index_name = 'uk_sys_workflow_task_user' and column_name = 'notice_kind') = 0,
  if((select count(*) from information_schema.statistics where table_schema = database()
      and table_name = 'sys_workflow_task' and index_name = 'uk_sys_workflow_task_user') > 0,
    'alter table sys_workflow_task drop index uk_sys_workflow_task_user, add unique key uk_sys_workflow_task_user (instance_id, node_round, record_type, assignee_user_id, notice_kind)',
    'alter table sys_workflow_task add unique key uk_sys_workflow_task_user (instance_id, node_round, record_type, assignee_user_id, notice_kind)'),
  'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;

alter table sys_workflow_log
  modify event_type smallint unsigned not null comment '处理事件（0发起 1提交 2审批 3退回 4撤回 5转办 6加签 7抄送 8沟通 9上传 10下载 11打印 12生成通知单 13关闭 14系统取消 15系统办结 16终止）',
  modify result_type tinyint unsigned not null comment '处理结果（0已处理 1已流转 2已退回 3已取消 4已办结 5异常终止）';

set @ddl := if((select count(*) from information_schema.columns where table_schema = database() and table_name = 'sf_nuclear_quality_plan' and column_name = 'status') = 1,
  'alter table sf_nuclear_quality_plan modify status tinyint unsigned not null default 0 comment ''状态（0草稿 1编制中 2审批中 3已完成 4已关闭 5异常终止）''',
  'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;
set @ddl := if((select count(*) from information_schema.columns where table_schema = database() and table_name = 'sf_nuclear_quality_plan' and column_name in ('del_flag','plan_id')) = 2
  and (select count(*) from information_schema.statistics where table_schema = database() and table_name = 'sf_nuclear_quality_plan' and index_name = 'idx_sf_nqp_list') = 0,
  'alter table sf_nuclear_quality_plan add key idx_sf_nqp_list (del_flag, plan_id)', 'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;
set @ddl := if((select count(*) from information_schema.columns where table_schema = database() and table_name = 'sf_nuclear_quality_plan' and column_name in ('project_name','plan_no','revision','del_flag')) = 4
  and (select count(*) from information_schema.statistics where table_schema = database() and table_name = 'sf_nuclear_quality_plan' and index_name = 'idx_sf_nqp_unique_lookup') = 0,
  'alter table sf_nuclear_quality_plan add key idx_sf_nqp_unique_lookup (project_name, plan_no, revision, del_flag)', 'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;
-- 存量库可能已有 workflow_instance_id 单列旧索引；先升级为包含 del_flag 的关联过滤索引。
set @sf_nqp_workflow_idx_cols := (select group_concat(column_name order by seq_in_index) from information_schema.statistics
  where table_schema = database() and table_name = 'sf_nuclear_quality_plan' and index_name = 'idx_sf_nqp_workflow_instance');
set @ddl := if(@sf_nqp_workflow_idx_cols is not null and @sf_nqp_workflow_idx_cols <> 'workflow_instance_id,del_flag',
  'alter table sf_nuclear_quality_plan drop index idx_sf_nqp_workflow_instance', 'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;
set @ddl := if((select count(*) from information_schema.columns where table_schema = database() and table_name = 'sf_nuclear_quality_plan' and column_name in ('workflow_instance_id','del_flag')) = 2
  and (select count(*) from information_schema.statistics where table_schema = database() and table_name = 'sf_nuclear_quality_plan' and index_name = 'idx_sf_nqp_workflow_instance') = 0,
  'alter table sf_nuclear_quality_plan add key idx_sf_nqp_workflow_instance (workflow_instance_id, del_flag)', 'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;

alter table sys_workflow_instance
  modify instance_id bigint not null auto_increment comment '流程实例ID',
  modify config_id bigint not null comment '流程配置ID',
  modify flow_code varchar(32) not null comment '流程编码',
  modify flow_name varchar(100) not null comment '流程名称',
  modify version varchar(32) not null comment '流程版本',
  modify business_no varchar(100) default '' comment '业务单号',
  modify current_node_index int not null default 0 comment '当前节点序号',
  modify current_node_name varchar(100) default '' comment '当前节点名称',
  modify current_node_type tinyint unsigned null default null comment '当前节点类型（0填报 1审批 2抄送 3结束）',
  modify current_node_role varchar(100) default '' comment '当前节点角色',
  modify current_assignee varchar(500) default '' comment '当前办理人编码快照',
  modify current_assignee_name varchar(500) default '' comment '当前办理人名称快照',
  modify current_action varchar(50) default '' comment '最近动作',
  modify instance_status tinyint unsigned not null default 0 comment '实例状态（0运行中 1已完成 2已拒绝 3异常终止 4已取消）',
  modify config_snapshot longtext comment '流程配置快照JSON',
  modify del_flag varchar(20) not null default '0' comment '删除标记：0未删除，删除后写入本行自增主键值',
  modify create_by varchar(64) default '' comment '创建者',
  modify create_time datetime comment '创建时间',
  modify update_by varchar(64) default '' comment '更新者',
  modify update_time datetime comment '更新时间',
  modify remark varchar(500) default '' comment '备注',
  comment='流程实例表';

set @ddl := if((select count(*) from information_schema.columns where table_schema = database() and table_name = 'sys_workflow_instance' and column_name = 'rollback_context_json') = 0,
  'alter table sys_workflow_instance add column rollback_context_json longtext null comment ''当前有效回退上下文JSON'' after config_snapshot',
  'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;

-- 回退是独立于驳回(reject)的流程动作，业务页与通用流程均按 rollback 按钮权限校验。
insert into sys_menu(menu_name, parent_id, order_num, path, component, query, route_name,
  is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
select concat(parent.menu_name, '回退'), parent.menu_id, 90, '#', '', '', '',
  1, 0, 'F', '0', '0', concat(seed.perm_prefix, ':rollback'), '#', 'admin', sysdate(), '', null, ''
from (
  select 153 menu_id, 'planManagement:nuclearQualityPlan' perm_prefix union all
  select 221, 'workContact:internalContact' union all
  select 157, 'planManagement:witnessNotice' union all
  select 158, 'planManagement:internalWitnessPlan' union all
  select 189, 'planManagement:cnncQualityPlanChange'
) seed
inner join sys_menu parent on parent.menu_id = seed.menu_id
where parent.menu_type in ('M', 'C')
  and parent.del_flag = '0'
  and not exists (
    select 1 from sys_menu child
    where child.parent_id = parent.menu_id
      and child.perms = concat(seed.perm_prefix, ':rollback')
      and child.del_flag = '0'
  );

-- 业务表主键统一为 bigint；仅当历史 business_id 全为数字时执行转换，避免破坏异常旧数据。
set @ddl := if((select count(*) from information_schema.columns where table_schema = database() and table_name = 'sys_workflow_instance' and column_name = 'business_id') = 1
  and (select count(*) from sys_workflow_instance where business_id is null or cast(business_id as char) not regexp '^[0-9]+$') = 0,
  'alter table sys_workflow_instance modify business_id bigint not null comment ''业务主键''',
  'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;
set @ddl := if((select count(*) from information_schema.columns where table_schema = database() and table_name = 'sys_workflow_log' and column_name = 'business_id') = 1
  and (select count(*) from sys_workflow_log where business_id is null or cast(business_id as char) not regexp '^[0-9]+$') = 0,
  'alter table sys_workflow_log modify business_id bigint not null comment ''业务主键''',
  'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;

-- 流程实例唯一约束按稳定业务编码 form_key + business_id 生效；历史 form_type 约束仅兼容旧数据迁移。
set @wf_instance_business_dup := (select count(*) from (
  select form_key, business_id, del_flag from sys_workflow_instance group by form_key, business_id, del_flag having count(*) > 1
) t);
set @wf_instance_business_uk_cols := (select group_concat(column_name order by seq_in_index) from information_schema.statistics
  where table_schema = database() and table_name = 'sys_workflow_instance' and index_name = 'uk_sys_workflow_instance_business');
set @ddl := if(@wf_instance_business_dup = 0 and @wf_instance_business_uk_cols is not null and @wf_instance_business_uk_cols <> 'form_key,business_id,del_flag',
  'alter table sys_workflow_instance drop index uk_sys_workflow_instance_business', 'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;
set @ddl := if(@wf_instance_business_dup = 0
  and (select count(*) from information_schema.statistics where table_schema = database() and table_name = 'sys_workflow_instance' and index_name = 'uk_sys_workflow_instance_business') = 0,
  'alter table sys_workflow_instance add unique key uk_sys_workflow_instance_business (form_key, business_id, del_flag)', 'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;
set @wf_instance_business_uk_cols := (select group_concat(column_name order by seq_in_index) from information_schema.statistics
  where table_schema = database() and table_name = 'sys_workflow_instance' and index_name = 'uk_sys_workflow_instance_business');
set @ddl := if(@wf_instance_business_uk_cols = 'form_key,business_id,del_flag'
  and (select count(*) from information_schema.statistics where table_schema = database() and table_name = 'sys_workflow_instance' and index_name = 'idx_sys_workflow_instance_form_business') > 0,
  'alter table sys_workflow_instance drop index idx_sys_workflow_instance_form_business', 'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;

create table if not exists sys_workflow_config_snapshot (
  snapshot_id bigint not null auto_increment comment '流程配置发布快照ID',
  config_id bigint not null comment '流程配置ID',
  flow_code varchar(32) not null comment '流程编码',
  flow_name varchar(100) not null comment '流程名称',
  form_type bigint not null comment '关联菜单ID',
  form_key tinyint unsigned not null comment '业务表单编码（0核电质量计划 1工作联系单 2质量监督放行 3RCA 4见证通知管理 5厂内见证计划）',
  version varchar(32) not null comment '流程版本',
  manager_user_id bigint null comment '流程管理员用户ID',
  manager_user_name varchar(100) not null default '' comment '流程管理员姓名快照',
  config_fingerprint varchar(255) default '' comment '配置指纹',
  config_snapshot longtext comment '流程配置快照JSON',
  del_flag varchar(20) not null default '0' comment '删除标记：0未删除，删除后写入本行自增主键值',
  create_by varchar(64) default '' comment '创建者',
  create_time datetime comment '创建时间',
  remark varchar(1000) default '' comment '备注',
  primary key (snapshot_id),
  key idx_sys_workflow_snapshot_form (form_key, snapshot_id, del_flag),
  key idx_sys_workflow_snapshot_config (config_id, snapshot_id),
  key idx_sys_workflow_snapshot_flow (flow_code, version)
) engine=innodb auto_increment=100 comment='流程配置发布快照表';

update sys_dict_data set del_flag = cast(dict_code as char) where dict_type = 'sys_form_code_type' and del_flag = '0';
update sys_dict_type set del_flag = cast(dict_id as char) where dict_type = 'sys_form_code_type' and del_flag = '0';


insert into sys_role(role_name, role_key, role_sort, data_scope, menu_check_strictly, dept_check_strictly, status, del_flag, create_by, create_time, remark)
select seed.role_name, seed.role_key, seed.role_sort, '1', 1, 1, '0', '0', 'admin', sysdate(), '流程配置办理人角色'
from (
  select '发起人' role_name, 'workflow_initiator' role_key, 100 role_sort union all
  select '监造工程师', 'workflow_supervision_engineer', 101 union all
  select '监造专员', 'workflow_supervision_specialist', 102 union all
  select '质量主管', 'workflow_quality_supervisor', 103 union all
  select '项目经理', 'workflow_project_manager', 104 union all
  select '制造厂接口人', 'workflow_manufacturer_contact', 105 union all
  select '部门负责人', 'workflow_dept_leader', 106 union all
  select '工区质量员', 'workflow_work_area_quality', 107 union all
  select '资料管理员', 'workflow_document_admin', 108 union all
  select '物流部', 'workflow_logistics_dept', 109 union all
  select '外检现场', 'workflow_external_inspection', 110 union all
  select '制造质控', 'workflow_manufacturing_qc', 111 union all
  select '系统', 'workflow_system', 112 union all
  select '处理人', 'workflow_handler', 113 union all
  select '工艺部', 'workflow_process_dept', 114 union all
  select '工艺工程师', 'workflow_process_engineer', 115 union all
  select '监造管理专员', 'workflow_supervision_admin_specialist', 116 union all
  select '物流专员', 'workflow_logistics_specialist', 117
) seed
where not exists (
  select 1
  from sys_role role_check
  where role_check.del_flag = '0'
    and (role_check.role_name = seed.role_name or role_check.role_key = seed.role_key)
);

insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('151', '流程配置', '1', '8', 'workflow-config', 'system/WorkflowConfig/index', '', '', 1, 0, 'C', '0', '0', 'system:workflowConfig:list', 'tree-table', 'admin', sysdate(), '', null, '流程配置菜单')
on duplicate key update menu_name = values(menu_name), parent_id = values(parent_id), order_num = values(order_num), path = values(path), component = values(component), perms = values(perms);
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('137', '流程配置查询', '151', '1', '#', '', '', '', 1, 0, 'F', '0', '0', 'system:workflowConfig:query', '#', 'admin', sysdate(), '', null, '')
on duplicate key update menu_name = values(menu_name), parent_id = values(parent_id), order_num = values(order_num), perms = values(perms);
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('138', '流程配置新增', '151', '2', '#', '', '', '', 1, 0, 'F', '0', '0', 'system:workflowConfig:add', '#', 'admin', sysdate(), '', null, '')
on duplicate key update menu_name = values(menu_name), parent_id = values(parent_id), order_num = values(order_num), perms = values(perms);
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('139', '流程配置修改', '151', '3', '#', '', '', '', 1, 0, 'F', '0', '0', 'system:workflowConfig:edit', '#', 'admin', sysdate(), '', null, '')
on duplicate key update menu_name = values(menu_name), parent_id = values(parent_id), order_num = values(order_num), perms = values(perms);
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('140', '流程配置删除', '151', '4', '#', '', '', '', 1, 0, 'F', '0', '0', 'system:workflowConfig:remove', '#', 'admin', sysdate(), '', null, '')
on duplicate key update menu_name = values(menu_name), parent_id = values(parent_id), order_num = values(order_num), perms = values(perms);
set @workflow_log_menu := (select menu_id from sys_menu where perms = 'system:workflowLog:list' or component = 'system/WorkflowLog/index' order by menu_id limit 1);
insert into sys_menu(menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
select '流程日志', 1, 9, 'workflow-log', 'system/WorkflowLog/index', '', '', 1, 0, 'C', '0', '0', 'system:workflowLog:list', 'history', 'admin', sysdate(), '', null, '流程日志查询菜单'
where @workflow_log_menu is null;
set @workflow_log_menu := coalesce(@workflow_log_menu, (select menu_id from sys_menu where perms = 'system:workflowLog:list' or component = 'system/WorkflowLog/index' order by menu_id desc limit 1));
update sys_menu
set menu_name = '流程日志', parent_id = 1, order_num = 9, path = 'workflow-log', component = 'system/WorkflowLog/index', perms = 'system:workflowLog:list', icon = 'history', status = '0', remark = '流程日志查询菜单'
where menu_id = @workflow_log_menu;

set @workbench_menu := (select menu_id from sys_menu where perms = 'system:workbench:list' or component = 'system/Workbench/index' order by menu_id limit 1);
-- 个人工作台和通知待办保持独立页面入口；重复执行只补缺失菜单和授权。
insert into sys_menu(menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
select 141, '个人工作台', 0, 0, 'workbench', 'system/Workbench/index', '', '', 1, 0, 'C', '0', '0', 'system:workbench:list', 'dashboard', 'admin', sysdate(), '', null, '个人工作台页面'
where @workbench_menu is null
on duplicate key update menu_name = values(menu_name), parent_id = values(parent_id), order_num = values(order_num), path = values(path), component = values(component), menu_type = values(menu_type), perms = values(perms), icon = values(icon), status = values(status);
set @workbench_menu := coalesce(@workbench_menu, 141);
update sys_menu set menu_name = '个人工作台', parent_id = 0, order_num = 0, path = 'workbench', component = 'system/Workbench/index', menu_type = 'C', perms = 'system:workbench:list', icon = 'dashboard', status = '0', remark = '个人工作台页面' where menu_id = @workbench_menu;
insert into sys_menu(menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
select 196, '个人工作台查询', @workbench_menu, 1, '#', '', '', '', 1, 0, 'F', '0', '0', 'system:workbench:query', '#', 'admin', sysdate(), '', null, ''
where not exists (select 1 from sys_menu where perms = 'system:workbench:query');
update sys_menu set menu_name = '个人工作台查询', parent_id = @workbench_menu, order_num = 1, menu_type = 'F', perms = 'system:workbench:query', status = '0' where perms = 'system:workbench:query';
set @wf_task_menu := (select menu_id from sys_menu where perms = 'system:workflowTask:list' or component = 'system/WorkflowTask/index' order by menu_id limit 1);
insert into sys_menu(menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
select 142, '通知待办', 0, 1, 'workflow-task', 'system/WorkflowTask/index', '', '', 1, 0, 'C', '0', '0', 'system:workflowTask:list', 'bell', 'admin', sysdate(), '', null, '通知待办菜单'
where @wf_task_menu is null
on duplicate key update menu_name = values(menu_name), parent_id = values(parent_id), order_num = values(order_num), path = values(path), component = values(component), perms = values(perms), icon = values(icon), status = values(status);
set @wf_task_menu := coalesce(@wf_task_menu, 142);
update sys_menu set menu_name = '通知待办', parent_id = 0, order_num = 1, path = 'workflow-task', component = 'system/WorkflowTask/index', menu_type = 'C', perms = 'system:workflowTask:list', icon = 'bell', status = '0', remark = '通知待办菜单' where menu_id = @wf_task_menu;
insert into sys_menu(menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
select 197, '通知待办查询', @wf_task_menu, 1, '#', '', '', '', 1, 0, 'F', '0', '0', 'system:workflowTask:query', '#', 'admin', sysdate(), '', null, ''
where not exists (select 1 from sys_menu where perms = 'system:workflowTask:query');
update sys_menu set menu_name = '通知待办查询', parent_id = @wf_task_menu, order_num = 1, menu_type = 'F', perms = 'system:workflowTask:query', status = '0' where perms = 'system:workflowTask:query';
insert into sys_menu(menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
select 198, '通知待办已读', @wf_task_menu, 2, '#', '', '', '', 1, 0, 'F', '0', '0', 'system:workflowTask:read', '#', 'admin', sysdate(), '', null, ''
where not exists (select 1 from sys_menu where perms = 'system:workflowTask:read');
update sys_menu set menu_name = '通知待办已读', parent_id = @wf_task_menu, order_num = 2, menu_type = 'F', perms = 'system:workflowTask:read', status = '0' where perms = 'system:workflowTask:read';
insert ignore into sys_role_menu(role_id, menu_id)
select role_id, @workbench_menu from sys_role where del_flag = '0';
insert ignore into sys_role_menu(role_id, menu_id)
select r.role_id, m.menu_id
from sys_role r
join sys_menu m on m.parent_id = @workbench_menu and m.perms = 'system:workbench:query'
where r.del_flag = '0';
insert ignore into sys_role_menu(role_id, menu_id)
select role_id, @wf_task_menu from sys_role where del_flag = '0';
insert ignore into sys_role_menu(role_id, menu_id)
select r.role_id, m.menu_id
from sys_role r
join sys_menu m on m.parent_id = @wf_task_menu and m.perms in ('system:workflowTask:query', 'system:workflowTask:read')
where r.del_flag = '0';

insert ignore into sys_role_menu(role_id, menu_id)
select role_id, 151 from sys_role_menu where menu_id = 1;
insert ignore into sys_role_menu(role_id, menu_id)
select role_id, 137 from sys_role_menu where menu_id = 1;
insert ignore into sys_role_menu(role_id, menu_id)
select role_id, 138 from sys_role_menu where menu_id = 1;
insert ignore into sys_role_menu(role_id, menu_id)
select role_id, 139 from sys_role_menu where menu_id = 1;
insert ignore into sys_role_menu(role_id, menu_id)
select role_id, 140 from sys_role_menu where menu_id = 1;
insert ignore into sys_role_menu(role_id, menu_id)
select role_id, @workflow_log_menu from sys_role_menu where menu_id = 1 and @workflow_log_menu is not null;

set @wf_menu_hd_quality := 153;
set @wf_menu_work_contact := (
  select menu_id from sys_menu
  where perms = 'workContact:internalContact:list'
     or component = 'workContact/index'
     or (menu_name = '工作联系单' and path = 'work-contact')
  order by case when perms = 'workContact:internalContact:list' or component = 'workContact/index' then 0 else 1 end,
           menu_id desc
  limit 1
);
set @wf_menu_quality_release := 155;
set @wf_menu_rca := 156;
set @wf_menu_witness_notice := 157;
set @wf_menu_internal_witness := 158;

insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('153', '核电质量计划', '0', '1', 'nuclear-quality-plan', 'planManagement/nuclearQualityPlan/index', '', '', 1, 0, 'C', '0', '0', 'planManagement:nuclearQualityPlan:list', 'form', 'admin', sysdate(), '', null, '核电质量计划业务菜单')
on duplicate key update menu_name = values(menu_name), parent_id = values(parent_id), order_num = values(order_num), path = values(path), component = values(component), visible = values(visible), status = values(status), perms = values(perms), icon = values(icon), remark = values(remark);
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('182', '核电质量计划查询', '153', '1', '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:nuclearQualityPlan:query', '#', 'admin', sysdate(), '', null, '')
on duplicate key update menu_name = values(menu_name), parent_id = values(parent_id), order_num = values(order_num), perms = values(perms), status = values(status);
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('183', '核电质量计划新增', '153', '2', '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:nuclearQualityPlan:add', '#', 'admin', sysdate(), '', null, '')
on duplicate key update menu_name = values(menu_name), parent_id = values(parent_id), order_num = values(order_num), perms = values(perms), status = values(status);
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('184', '核电质量计划修改', '153', '3', '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:nuclearQualityPlan:edit', '#', 'admin', sysdate(), '', null, '')
on duplicate key update menu_name = values(menu_name), parent_id = values(parent_id), order_num = values(order_num), perms = values(perms), status = values(status);
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('185', '核电质量计划删除', '153', '4', '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:nuclearQualityPlan:remove', '#', 'admin', sysdate(), '', null, '')
on duplicate key update menu_name = values(menu_name), parent_id = values(parent_id), order_num = values(order_num), perms = values(perms), status = values(status);
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('186', '核电质量计划导入', '153', '5', '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:nuclearQualityPlan:import', '#', 'admin', sysdate(), '', null, '')
on duplicate key update menu_name = values(menu_name), parent_id = values(parent_id), order_num = values(order_num), perms = values(perms), status = values(status);
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('187', '核电质量计划导出', '153', '6', '#', '', '', '', 1, 0, 'F', '0', '0', 'planManagement:nuclearQualityPlan:export', '#', 'admin', sysdate(), '', null, '')
on duplicate key update menu_name = values(menu_name), parent_id = values(parent_id), order_num = values(order_num), perms = values(perms), status = values(status);
-- 升版是独立权限，不复用或迁移旧复制授权；现有库使用 version_upgrade 脚本清理旧权限。
set @nqp_upgrade_menu_id = (select coalesce(max(menu_id),0)+1 from sys_menu);
insert into sys_menu(menu_id,menu_name,parent_id,order_num,path,menu_type,visible,status,perms,create_by,create_time)
select @nqp_upgrade_menu_id,'核电质量计划升版',@wf_menu_hd_quality,7,'#','F','0','0',
       'planManagement:nuclearQualityPlan:upgrade','admin',now()
where not exists(select 1 from sys_menu where perms='planManagement:nuclearQualityPlan:upgrade');

set @next_menu_id := (select coalesce(max(menu_id), 0) from sys_menu);
insert into sys_menu(menu_id, menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
select @next_menu_id := @next_menu_id + 1, seed.menu_name, @wf_menu_hd_quality, seed.order_num, '#', '', '', '', 1, 0, 'F', '0', '0', seed.perms, '#', 'admin', sysdate(), '', null, ''
from (
  select '核电质量计划提交' menu_name, 80 order_num, 'planManagement:nuclearQualityPlan:submit' perms union all
  select '核电质量计划撤回', 81, 'planManagement:nuclearQualityPlan:withdraw' union all
  select '核电质量计划驳回', 82, 'planManagement:nuclearQualityPlan:reject' union all
  select '核电质量计划回退', 83, 'planManagement:nuclearQualityPlan:rollback' union all
  select '核电质量计划转办', 84, 'planManagement:nuclearQualityPlan:transfer' union all
  select '核电质量计划沟通', 85, 'planManagement:nuclearQualityPlan:communicate'
) seed
where not exists (
  select 1 from sys_menu existed
  where existed.parent_id = @wf_menu_hd_quality
    and existed.perms = seed.perms
);
update sys_menu m
join (
  select '核电质量计划提交' menu_name, 80 order_num, 'planManagement:nuclearQualityPlan:submit' perms union all
  select '核电质量计划撤回', 81, 'planManagement:nuclearQualityPlan:withdraw' union all
  select '核电质量计划驳回', 82, 'planManagement:nuclearQualityPlan:reject' union all
  select '核电质量计划回退', 83, 'planManagement:nuclearQualityPlan:rollback' union all
  select '核电质量计划转办', 84, 'planManagement:nuclearQualityPlan:transfer' union all
  select '核电质量计划沟通', 85, 'planManagement:nuclearQualityPlan:communicate'
) seed on seed.perms = m.perms
set m.menu_name = seed.menu_name,
    m.parent_id = @wf_menu_hd_quality,
    m.order_num = seed.order_num,
    m.menu_type = 'F',
    m.visible = '0',
    m.status = '0'
where m.parent_id = @wf_menu_hd_quality;
insert into sys_menu(menu_name, parent_id, order_num, path, component, query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
select '工作联系单', 0, 2, 'work-contact', 'system/WorkflowConfig/index', '', '', 1, 0, 'C', '1', '0', '', 'form', 'admin', sysdate(), '', null, '工作流关联业务菜单'
where @wf_menu_work_contact is null;
set @wf_menu_work_contact := coalesce(@wf_menu_work_contact, last_insert_id());
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('155', '质量监装放行', '0', '3', 'quality-release', 'system/WorkflowConfig/index', '', '', 1, 0, 'C', '1', '0', '', 'form', 'admin', sysdate(), '', null, '工作流关联业务菜单')
on duplicate key update menu_name = values(menu_name), parent_id = values(parent_id), order_num = values(order_num), path = values(path), component = values(component), visible = values(visible), status = values(status), remark = values(remark);
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('156', 'RCA', '0', '4', 'rca', 'system/WorkflowConfig/index', '', '', 1, 0, 'C', '1', '0', '', 'form', 'admin', sysdate(), '', null, '工作流关联业务菜单')
on duplicate key update menu_name = values(menu_name), parent_id = values(parent_id), order_num = values(order_num), path = values(path), component = values(component), visible = values(visible), status = values(status), remark = values(remark);
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('157', '见证通知管理', '0', '5', 'witness-notice', 'system/WorkflowConfig/index', '', '', 1, 0, 'C', '1', '0', '', 'form', 'admin', sysdate(), '', null, '工作流关联业务菜单')
on duplicate key update menu_name = values(menu_name), parent_id = values(parent_id), order_num = values(order_num), path = values(path), component = values(component), visible = values(visible), status = values(status), remark = values(remark);
insert into sys_menu (`menu_id`, `menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`, `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`) values('158', '厂内见证计划', '0', '6', 'internal-witness-plan', 'system/WorkflowConfig/index', '', '', 1, 0, 'C', '1', '0', '', 'form', 'admin', sysdate(), '', null, '工作流关联业务菜单')
on duplicate key update menu_name = values(menu_name), parent_id = values(parent_id), order_num = values(order_num), path = values(path), component = values(component), visible = values(visible), status = values(status), remark = values(remark);

set @ddl := if((select count(*) from information_schema.columns where table_schema = database() and table_name = 'sys_workflow_config' and column_name = 'form_key') = 0,
  'alter table sys_workflow_config add column form_key tinyint unsigned null comment ''业务表单编码（0核电质量计划 1工作联系单 2质量监督放行 3RCA 4见证通知管理 5厂内见证计划）'' after form_type',
  'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;
set @ddl := if((select count(*) from information_schema.columns where table_schema = database() and table_name = 'sys_workflow_instance' and column_name = 'form_key') = 0,
  'alter table sys_workflow_instance add column form_key tinyint unsigned null comment ''业务表单编码（0核电质量计划 1工作联系单 2质量监督放行 3RCA 4见证通知管理 5厂内见证计划）'' after form_type',
  'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;
set @ddl := if((select count(*) from information_schema.columns where table_schema = database() and table_name = 'sys_workflow_config_snapshot' and column_name = 'form_key') = 0,
  'alter table sys_workflow_config_snapshot add column form_key tinyint unsigned null comment ''业务表单编码（0核电质量计划 1工作联系单 2质量监督放行 3RCA 4见证通知管理 5厂内见证计划）'' after form_type',
  'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;
-- 流程管理员是配置负责人元数据，迁移只补字段，不参与实例运行表。
set @ddl := if((select count(*) from information_schema.columns where table_schema = database() and table_name = 'sys_workflow_config' and column_name = 'manager_user_id') = 0,
  'alter table sys_workflow_config add column manager_user_id bigint null comment ''流程管理员用户ID'' after version',
  'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;
set @ddl := if((select count(*) from information_schema.columns where table_schema = database() and table_name = 'sys_workflow_config' and column_name = 'manager_user_name') = 0,
  'alter table sys_workflow_config add column manager_user_name varchar(100) not null default '''' comment ''流程管理员姓名快照'' after manager_user_id',
  'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;
set @ddl := if((select count(*) from information_schema.columns where table_schema = database() and table_name = 'sys_workflow_config_snapshot' and column_name = 'manager_user_id') = 0,
  'alter table sys_workflow_config_snapshot add column manager_user_id bigint null comment ''流程管理员用户ID'' after version',
  'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;
set @ddl := if((select count(*) from information_schema.columns where table_schema = database() and table_name = 'sys_workflow_config_snapshot' and column_name = 'manager_user_name') = 0,
  'alter table sys_workflow_config_snapshot add column manager_user_name varchar(100) not null default '''' comment ''流程管理员姓名快照'' after manager_user_id',
  'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;

update sys_workflow_config set form_type = @wf_menu_work_contact where cast(form_type as char) = '工作联系单';
update sys_workflow_config set form_type = @wf_menu_quality_release where cast(form_type as char) in ('质量监督放行', '质量监装放行');
update sys_workflow_config set form_type = @wf_menu_rca where cast(form_type as char) = 'RCA';
update sys_workflow_config set form_type = @wf_menu_witness_notice where cast(form_type as char) = '见证通知管理';
update sys_workflow_config set form_type = @wf_menu_internal_witness where cast(form_type as char) = '厂内见证计划';
update sys_workflow_config set form_type = @wf_menu_hd_quality where cast(form_type as char) = '核电质量计划';

update sys_workflow_instance set form_type = @wf_menu_work_contact where cast(form_type as char) = '工作联系单';
update sys_workflow_instance set form_type = @wf_menu_quality_release where cast(form_type as char) in ('质量监督放行', '质量监装放行');
update sys_workflow_instance set form_type = @wf_menu_rca where cast(form_type as char) = 'RCA';
update sys_workflow_instance set form_type = @wf_menu_witness_notice where cast(form_type as char) = '见证通知管理';
update sys_workflow_instance set form_type = @wf_menu_internal_witness where cast(form_type as char) = '厂内见证计划';
update sys_workflow_instance set form_type = @wf_menu_hd_quality where cast(form_type as char) = '核电质量计划';

update sys_workflow_config_snapshot set form_type = @wf_menu_work_contact where cast(form_type as char) = '工作联系单';
update sys_workflow_config_snapshot set form_type = @wf_menu_quality_release where cast(form_type as char) in ('质量监督放行', '质量监装放行');
update sys_workflow_config_snapshot set form_type = @wf_menu_rca where cast(form_type as char) = 'RCA';
update sys_workflow_config_snapshot set form_type = @wf_menu_witness_notice where cast(form_type as char) = '见证通知管理';
update sys_workflow_config_snapshot set form_type = @wf_menu_internal_witness where cast(form_type as char) = '厂内见证计划';
update sys_workflow_config_snapshot set form_type = @wf_menu_hd_quality where cast(form_type as char) = '核电质量计划';

update sys_workflow_config set form_key = 1 where form_type = @wf_menu_work_contact or cast(form_type as char) = '工作联系单';
update sys_workflow_config set form_key = 2 where form_type = @wf_menu_quality_release or cast(form_type as char) in ('质量监督放行', '质量监装放行');
update sys_workflow_config set form_key = 3 where form_type = @wf_menu_rca or cast(form_type as char) = 'RCA';
update sys_workflow_config set form_key = 4 where form_type = @wf_menu_witness_notice or cast(form_type as char) = '见证通知管理';
update sys_workflow_config set form_key = 5 where form_type = @wf_menu_internal_witness or cast(form_type as char) = '厂内见证计划';
update sys_workflow_config set form_key = 0 where form_type = @wf_menu_hd_quality or cast(form_type as char) = '核电质量计划';

update sys_workflow_instance set form_key = 1 where form_type = @wf_menu_work_contact or cast(form_type as char) = '工作联系单';
update sys_workflow_instance set form_key = 2 where form_type = @wf_menu_quality_release or cast(form_type as char) in ('质量监督放行', '质量监装放行');
update sys_workflow_instance set form_key = 3 where form_type = @wf_menu_rca or cast(form_type as char) = 'RCA';
update sys_workflow_instance set form_key = 4 where form_type = @wf_menu_witness_notice or cast(form_type as char) = '见证通知管理';
update sys_workflow_instance set form_key = 5 where form_type = @wf_menu_internal_witness or cast(form_type as char) = '厂内见证计划';
update sys_workflow_instance set form_key = 0 where form_type = @wf_menu_hd_quality or cast(form_type as char) = '核电质量计划';

update sys_workflow_config_snapshot set form_key = 1 where form_type = @wf_menu_work_contact or cast(form_type as char) = '工作联系单';
update sys_workflow_config_snapshot set form_key = 2 where form_type = @wf_menu_quality_release or cast(form_type as char) in ('质量监督放行', '质量监装放行');
update sys_workflow_config_snapshot set form_key = 3 where form_type = @wf_menu_rca or cast(form_type as char) = 'RCA';
update sys_workflow_config_snapshot set form_key = 4 where form_type = @wf_menu_witness_notice or cast(form_type as char) = '见证通知管理';
update sys_workflow_config_snapshot set form_key = 5 where form_type = @wf_menu_internal_witness or cast(form_type as char) = '厂内见证计划';
update sys_workflow_config_snapshot set form_key = 0 where form_type = @wf_menu_hd_quality or cast(form_type as char) = '核电质量计划';

alter table sys_workflow_config
  modify form_type bigint not null comment '关联菜单ID';
alter table sys_workflow_config
  modify form_key tinyint unsigned not null comment '业务表单编码（0核电质量计划 1工作联系单 2质量监督放行 3RCA 4见证通知管理 5厂内见证计划）';
alter table sys_workflow_config
  modify status tinyint unsigned not null default 1 comment '状态（0启用 1停用）';
alter table sys_workflow_instance
  modify form_type bigint not null comment '关联菜单ID';
alter table sys_workflow_instance
  modify form_key tinyint unsigned not null comment '业务表单编码（0核电质量计划 1工作联系单 2质量监督放行 3RCA 4见证通知管理 5厂内见证计划）';
alter table sys_workflow_config_snapshot
  modify form_type bigint not null comment '关联菜单ID';
alter table sys_workflow_config_snapshot
  modify form_key tinyint unsigned not null comment '业务表单编码（0核电质量计划 1工作联系单 2质量监督放行 3RCA 4见证通知管理 5厂内见证计划）';

-- 旧任务只迁移能确认的数据；处理内容保持空值，避免伪造历史业务摘要。
insert into sys_workflow_log(instance_id, task_id, config_id, flow_code, flow_name, flow_version,
  form_key, business_id, business_no, node_round, node_index, node_code, node_name, node_type,
  to_node_code, to_node_name, operator_type, operator_user_id, operator_user_name,
  operator_role_id, operator_role_name, event_type, result_type, process_content, opinion,
  detail_json, record_type, operate_time, create_time, del_flag)
select i.instance_id, t.task_id, i.config_id, i.flow_code, i.flow_name, i.version,
  i.form_key, i.business_id, i.business_no, t.node_round, t.node_index, t.node_code, t.node_name, null,
  t.to_node_code, t.to_node_name, if(t.assignee_user_id is null, 1, 0), t.assignee_user_id, t.assignee_user_name,
  t.assignee_role_id, t.assignee_role_name,
  case t.action_code when 'submit' then 1 when 'approve' then 2 when 'reject' then 3
    when 'withdraw' then 4 when 'transfer' then 5 when 'addSign' then 6 when 'cc' then 7
    when 'communicate' then 8 when 'upload' then 9 when 'download' then 10 when 'print' then 11
    when 'generateNotice' then 12 when 'close' then 13 else 14 end,
  case t.task_status when 2 then 2 when 3 then 3 else 0 end,
  '', t.opinion, null, 1, coalesce(t.operate_time, t.update_time, t.create_time, sysdate()), sysdate(), '0'
from sys_workflow_task t
inner join sys_workflow_instance i on i.instance_id = t.instance_id
where t.task_status in (1, 2, 3) and t.del_flag = '0'
  and not exists (select 1 from sys_workflow_log l where l.task_id = t.task_id and l.record_type = 1);

insert into sys_workflow_config(flow_code, flow_name, form_type, form_key, version, manager_user_id, manager_user_name, status, config_json, config_fingerprint, del_flag, create_by, create_time, update_by, update_time, remark)
values('WF_LXD', '工作联系单审批流', @wf_menu_work_contact, 1, 'v1.1', null, '', 0,
'{"sections":[{"key":"stage1_info","name":"信息录入","required":true},{"key":"stage2_pm","name":"项目经理协调","required":true},{"key":"stage3_biz","name":"业务部门处理","required":true},{"key":"stage4_audit","name":"审核","required":true}],"nodes":[{"name":"信息录入","type":0,"role":"监造工程师","operatorStrategy":"department","operatorRules":[{"scope":"质控部","role":"监造管理专员","staff":["张工","李监造"]}],"sectionKeys":["stage1_info"],"actions":["submit","withdraw","transfer","communicate","upload","cc"],"allowReject":false,"deadlineDays":0},{"name":"项目经理协调","type":1,"role":"项目经理","operatorStrategy":"role","sectionKeys":["stage2_pm"],"actions":["submit","reject","transfer","communicate","cc"],"allowReject":true,"deadlineDays":2},{"name":"业务部门处理","type":0,"role":"部门负责人","operatorStrategy":"department","operatorRules":[{"scope":"业务部门","role":"处理人","staff":["张工"]}],"sectionKeys":["stage3_biz"],"actions":["submit","withdraw","transfer","communicate","upload","cc"],"allowReject":false,"deadlineDays":5},{"name":"审核","type":1,"role":"监造工程师","operatorStrategy":"department","operatorRules":[{"scope":"质控部","role":"监造管理专员","staff":["张工","李监造"]}],"sectionKeys":["stage4_audit"],"actions":["submit","reject","communicate","print","cc","close"],"allowReject":true,"deadlineDays":3},{"nodeCode":"COMPLETED","name":"完成","type":3,"role":"系统","operatorStrategy":"role","sectionKeys":[],"actions":[],"allowReject":false,"deadlineDays":0}],"areaQualityMap":[]}',
'', '0', 'admin', sysdate(), '张工', '2026-06-05 10:00:00', '信息录入 → 项目经理协调（2天）→ 业务部门处理（5天）→ 审核关闭 → 完成；与「工作联系单」业务页四个业务节点一致。')
on duplicate key update flow_name = values(flow_name), form_type = values(form_type), form_key = values(form_key), version = if(sys_workflow_config.version is null or sys_workflow_config.version = '', values(version), sys_workflow_config.version), status = values(status), config_json = values(config_json), update_by = values(update_by), update_time = values(update_time), remark = values(remark);

set @wf_qmr_role_logistics := (select role_id from sys_role where role_key = 'workflow_logistics_dept' and status = '0' and del_flag = '0' limit 1);
set @wf_qmr_role_specialist := (select role_id from sys_role where role_key = 'workflow_supervision_specialist' and status = '0' and del_flag = '0' limit 1);
set @wf_qmr_role_external := (select role_id from sys_role where role_key = 'workflow_external_inspection' and status = '0' and del_flag = '0' limit 1);
set @wf_qmr_role_manager := (select role_id from sys_role where role_key = 'workflow_project_manager' and status = '0' and del_flag = '0' limit 1);
set @wf_qmr_role_system := (select role_id from sys_role where role_key = 'workflow_system' and status = '0' and del_flag = '0' limit 1);

insert into sys_workflow_config(flow_code, flow_name, form_type, form_key, version, manager_user_id, manager_user_name, status, config_json, config_fingerprint, del_flag, create_by, create_time, update_by, update_time, remark)
values('WF_QMJZ', '质量监装放行审批流', @wf_menu_quality_release, 2, 'v2.0', null, '', 0,
json_object(
  'sections', json_array(
    json_object('key','logistics_basic','name','物流发起','required',true),
    json_object('key','prep_files','name','放行准备','required',true),
    json_object('key','external_files','name','外检执行','required',true),
    json_object('key','approval_parallel','name','项目经理审批','required',true),
    json_object('key','monitor_approval','name','监造专员审批','required',true),
    json_object('key','monitor_preparation','name','监装准备','required',true),
    json_object('key','monitor_return','name','监装执行','required',true),
    json_object('key','monitor_confirmation','name','监装确认','required',true),
    json_object('key','monitor_release_approval','name','监装审批','required',true)),
  'nodes', json_array(
    json_object('nodeCode','LOGISTICS_START','signMode',0,'name','物流发起','type',0,'role','物流部','roleId',@wf_qmr_role_logistics,'operatorStrategy','department','sectionKeys',json_array('logistics_basic'),'actions',json_array('submit','withdraw','transfer','communicate','upload','cc'),'allowReject',false,'deadlineDays',0),
    json_object('nodeCode','RELEASE_PREPARATION','signMode',0,'name','放行准备','type',0,'role','监造专员','roleId',@wf_qmr_role_specialist,'operatorStrategy','department','sectionKeys',json_array('prep_files'),'actions',json_array('submit','withdraw','transfer','communicate','upload','cc'),'allowReject',false,'deadlineDays',3),
    json_object('nodeCode','EXTERNAL_INSPECTION','signMode',0,'name','外检执行','type',0,'role','外检现场','roleId',@wf_qmr_role_external,'operatorStrategy','role','sectionKeys',json_array('external_files'),'actions',json_array('submit','withdraw','transfer','communicate','upload','download'),'allowReject',false,'deadlineDays',5),
    json_object('nodeCode','PROJECT_MANAGER_APPROVAL','signMode',0,'name','项目经理审批','type',1,'role','项目经理','roleId',@wf_qmr_role_manager,'operatorStrategy','role','sectionKeys',json_array('approval_parallel'),'actions',json_array('submit','reject','communicate','upload','print','cc','close'),'allowReject',true,'deadlineDays',3),
    json_object('nodeCode','SUPERVISION_SPECIALIST_APPROVAL','signMode',0,'name','监造专员审批','type',1,'role','监造专员','roleId',@wf_qmr_role_specialist,'operatorStrategy','department','sectionKeys',json_array('monitor_approval'),'actions',json_array('submit','reject','communicate','upload','print','cc','close'),'allowReject',true,'deadlineDays',3),
    json_object('nodeCode','MONITOR_PREPARATION','signMode',0,'name','监装准备','type',0,'role','监造专员','roleId',@wf_qmr_role_specialist,'operatorStrategy','department','sectionKeys',json_array('monitor_preparation'),'actions',json_array('submit','withdraw','reject','rollback','transfer','communicate','upload'),'allowReject',true,'deadlineDays',3,'rollbackRule',json_object('range','allPrevious','resubmitMode','normal')),
    json_object('nodeCode','MONITOR_RETURN','signMode',0,'name','监装执行','type',0,'role','外检现场','roleId',@wf_qmr_role_external,'operatorStrategy','role','sectionKeys',json_array('monitor_return'),'actions',json_array('submit','withdraw','reject','rollback','transfer','communicate','upload','download'),'allowReject',true,'deadlineDays',5,'rollbackRule',json_object('range','allPrevious','resubmitMode','normal')),
    json_object('nodeCode','MONITOR_CONFIRMATION','signMode',0,'name','监装确认','type',1,'role','项目经理','roleId',@wf_qmr_role_manager,'operatorStrategy','role','sectionKeys',json_array('monitor_confirmation'),'actions',json_array('submit','withdraw','reject','rollback','communicate','upload'),'allowReject',true,'deadlineDays',3,'rollbackRule',json_object('range','allPrevious','resubmitMode','normal')),
    json_object('nodeCode','MONITOR_APPROVAL','signMode',0,'name','监装审批','type',1,'role','监造专员','roleId',@wf_qmr_role_specialist,'operatorStrategy','department','sectionKeys',json_array('monitor_release_approval'),'actions',json_array('submit','withdraw','reject','rollback','communicate','upload','close'),'allowReject',true,'deadlineDays',3,'rollbackRule',json_object('range','allPrevious','resubmitMode','normal')),
    json_object('nodeCode','COMPLETED','name','完成','type',3,'role','系统','roleId',@wf_qmr_role_system,'sectionKeys',json_array(),'actions',json_array(),'allowReject',false,'deadlineDays',0)),
  'areaQualityMap', json_array()),
'', '0', 'admin', sysdate(), 'admin', sysdate(), '质量放行五节点固定执行；开启监装时执行四个监装节点；最后为完成节点。')
-- 初始化脚本不得覆盖已经由正式重置脚本继承过现网办理人的 v2 配置。
on duplicate key update flow_name = values(flow_name), form_type = values(form_type), form_key = values(form_key), version = if(sys_workflow_config.version is null or sys_workflow_config.version = '', values(version), sys_workflow_config.version), status = values(status), config_json = if(sys_workflow_config.version = 'v2.0', sys_workflow_config.config_json, values(config_json)), update_by = values(update_by), update_time = values(update_time), remark = values(remark);

insert into sys_workflow_config(flow_code, flow_name, form_type, form_key, version, manager_user_id, manager_user_name, status, config_json, config_fingerprint, del_flag, create_by, create_time, update_by, update_time, remark)
values('WF_RCA', 'RCA 处理流程', @wf_menu_rca, 3, 'v2.1', null, '', 0,
'{"sections":[{"key":"problem","name":"问题登记","required":true},{"key":"analysis","name":"组织原因分析","required":true},{"key":"cause_review","name":"原因审核","required":true},{"key":"duty_measure","name":"责任判定与纠正措施","required":true},{"key":"close_verify","name":"关闭验证","required":true}],"nodes":[{"nodeCode":"PROBLEM","name":"问题登记","type":0,"role":"监造工程师","operatorStrategy":"role","sectionKeys":["problem"],"actions":["submit","withdraw","transfer","communicate","upload","cc"],"allowReject":false,"signMode":0,"deadlineDays":0,"submitButtonText":"提交至组织原因分析"},{"nodeCode":"ANALYSIS","name":"组织原因分析","type":0,"role":"监造专员","operatorStrategy":"role","sectionKeys":["analysis"],"actions":["submit","withdraw","transfer","communicate","upload","cc"],"allowReject":false,"signMode":1,"deadlineDays":7,"submitButtonText":"提交至原因审核"},{"nodeCode":"CAUSE_REVIEW","name":"原因审核","type":1,"role":"监造专员","operatorStrategy":"role","sectionKeys":["cause_review"],"actions":["submit","reject","transfer","communicate","cc"],"allowReject":true,"signMode":0,"deadlineDays":3,"submitButtonText":"提交至责任判定与纠正措施"},{"nodeCode":"DUTY_MEASURE","name":"责任判定与纠正措施","type":0,"role":"监造专员","operatorStrategy":"role","sectionKeys":["duty_measure"],"actions":["submit","withdraw","transfer","communicate","cc"],"allowReject":false,"signMode":1,"deadlineDays":14,"submitButtonText":"提交至关闭验证"},{"nodeCode":"CLOSE_VERIFY","name":"关闭验证","type":0,"role":"监造专员","operatorStrategy":"role","sectionKeys":["close_verify"],"actions":["submit","reject","communicate","print","cc","close"],"allowReject":true,"signMode":0,"deadlineDays":3,"submitButtonText":"提交"},{"nodeCode":"COMPLETED","name":"完成","type":3,"role":"系统","operatorStrategy":"role","sectionKeys":[],"actions":[],"allowReject":false,"deadlineDays":0}],"areaQualityMap":[]}',
'', '0', 'admin', sysdate(), '李监造', '2026-08-25 00:00:00', '问题登记 → 组织原因分析 → 原因审核 → 责任判定与纠正措施 → 关闭验证 → 完成；历史实例快照保持不变。')
on duplicate key update flow_name = values(flow_name), form_type = values(form_type), form_key = values(form_key), version = values(version), status = values(status), config_json = values(config_json), del_flag = values(del_flag), update_by = values(update_by), update_time = values(update_time), remark = values(remark);

select min(u.user_id) into @wf_rca_operator_user_id
from sys_user u inner join sys_user_role ur on ur.user_id=u.user_id
inner join sys_role_menu rm on rm.role_id=ur.role_id and rm.menu_id=@wf_menu_rca
where u.del_flag='0' and u.status='0' and u.active_flag='Y';
update sys_workflow_config
set version='v2.1',manager_user_id=@wf_rca_operator_user_id,
    config_json=json_set(config_json,
      '$.nodes[0].operatorUserIds',json_array(@wf_rca_operator_user_id),'$.nodes[1].operatorUserIds',json_array(@wf_rca_operator_user_id),
      '$.nodes[2].operatorUserIds',json_array(@wf_rca_operator_user_id),'$.nodes[3].operatorUserIds',json_array(@wf_rca_operator_user_id),
      '$.nodes[4].operatorUserIds',json_array(@wf_rca_operator_user_id)),
    config_fingerprint=concat('v2.1:rca-five-node-hold-v1:',coalesce(@wf_rca_operator_user_id,'none')),
    status=if(@wf_rca_operator_user_id is null,1,0),del_flag='0',
    update_by='admin',update_time=sysdate(),
    remark=if(@wf_rca_operator_user_id is null,'未找到可用稳定办理人，流程已停用','五业务节点流程已启用；历史实例快照保持不变')
where flow_code='WF_RCA';

-- 幂等补齐：历史现场若已存在这三条流程配置，只在缺少完成节点时追加；不改已有版本号，避免把现场高版本降级。
update sys_workflow_config
set config_json = json_set(
      config_json,
      '$.nodes',
      json_array_append(
        json_extract(config_json, '$.nodes'),
        '$',
        json_object(
          'nodeCode','COMPLETED',
          'name','完成',
          'type',3,
          'role','系统',
          'operatorStrategy','role',
          'sectionKeys',json_array(),
          'actions',json_array(),
          'allowReject',false,
          'deadlineDays',0
        )
      )
    ),
    update_by = 'admin',
    update_time = sysdate(),
    remark = concat(coalesce(remark, ''), if(coalesce(remark, '') = '', '', '；'), '已补齐尾部完成节点')
where flow_code in ('WF_LXD', 'WF_QMJZ', 'WF_RCA')
  and del_flag = '0'
  and json_valid(config_json) = 1
  and json_extract(config_json, '$.nodes') is not null
  and json_search(config_json, 'one', 'COMPLETED', null, '$.nodes[*].nodeCode') is null
  and json_search(config_json, 'one', '完成', null, '$.nodes[*].name') is null;

insert into sys_workflow_config(flow_code, flow_name, form_type, form_key, version, manager_user_id, manager_user_name, status, config_json, config_fingerprint, del_flag, create_by, create_time, update_by, update_time, remark)
values('WF_JZTZ', '见证通知审批流', @wf_menu_witness_notice, 4, 'v1.1', null, '', 0,
'{"sections":[{"key":"notice_entry","name":"见证通知信息录入","required":true},{"key":"cust_attend","name":"客户出席人员安排","required":true},{"key":"int_attend","name":"内部出席人员安排","required":true},{"key":"exec_entry","name":"见证执行信息录入","required":true},{"key":"notice_close","name":"审核关闭","required":true}],"nodes":[{"name":"见证通知信息录入","note":"（工区填写）","type":0,"role":"监造工程师","operatorStrategy":"role","sectionKeys":["notice_entry"],"actions":["submit","withdraw","transfer","communicate","upload"],"allowReject":false,"deadlineDays":0},{"name":"客户出席人员安排","note":"（质控监造填写 · 同步外部监理）","type":0,"role":"监造工程师","operatorStrategy":"role","sectionKeys":["cust_attend"],"actions":["submit","withdraw","transfer","communicate","cc"],"allowReject":false,"deadlineDays":3},{"name":"内部出席人员安排","note":"（制造质控填写）","type":0,"role":"制造质控","operatorStrategy":"role","sectionKeys":["int_attend"],"actions":["submit","withdraw","transfer","communicate","cc"],"allowReject":false,"deadlineDays":3},{"name":"见证执行信息录入","note":"（制造质控填写 · 现场结束后）","type":0,"role":"制造质控","operatorStrategy":"role","sectionKeys":["exec_entry"],"actions":["submit","withdraw","transfer","communicate","upload"],"allowReject":false,"deadlineDays":5},{"name":"审核关闭","note":"（监造管理 · 关闭后抄送相关人员）","type":1,"role":"监造工程师","operatorStrategy":"role","sectionKeys":["notice_close"],"actions":["submit","reject","communicate","print","cc","close"],"allowReject":true,"deadlineDays":3},{"name":"完成","type":3,"role":"系统","operatorStrategy":"role","sectionKeys":[],"actions":[],"allowReject":false,"deadlineDays":0}],"areaQualityMap":[]}',
'', '0', 'admin', sysdate(), '张工', '2026-06-05 10:00:00', '见证通知信息录入 → 客户出席人员安排 → 内部出席人员安排 → 见证执行信息录入 → 审核关闭 → 完成；与「见证通知管理」业务页五节点一致；首次提交后关联见证计划台账切为「待执行」，审核关闭后切为「已完成」。')
on duplicate key update flow_name = values(flow_name), form_type = values(form_type), form_key = values(form_key), version = values(version), status = values(status), config_json = values(config_json), update_by = values(update_by), update_time = values(update_time), remark = values(remark);

insert into sys_workflow_config(flow_code, flow_name, form_type, form_key, version, manager_user_id, manager_user_name, status, config_json, config_fingerprint, del_flag, create_by, create_time, update_by, update_time, remark)
values('WF_JZJH', '厂内见证计划下达确认流', @wf_menu_internal_witness, 5, 'v1.1', null, '', 0,
'{"sections":[{"key":"plan_basic","name":"计划基础信息","required":true},{"key":"area_confirm","name":"工区确认","required":true},{"key":"notice_ready","name":"通知准备","required":false}],"nodes":[{"name":"提交","type":0,"role":"监造工程师","operatorStrategy":"role","sectionKeys":["plan_basic"],"actions":["submit","withdraw","upload","print"],"allowReject":false,"deadlineDays":0},{"name":"待确认","type":1,"role":"工区质量员","operatorStrategy":"workArea","operatorRules":[{"scope":"试装","role":"工区质量员","staff":["张工","李监造"]},{"scope":"线圈","role":"工区质量员","staff":["王志嘉","王明洁"]},{"scope":"电装","role":"工区质量员","staff":["陈卫波","周有幸"]},{"scope":"电装（试装）","role":"工区质量员","staff":["陈卫波","周有幸"]},{"scope":"金工","role":"工区质量员","staff":["王监理"]}],"sectionKeys":["area_confirm"],"actions":["submit","reject","transfer","cc","communicate"],"allowReject":true,"deadlineDays":3},{"name":"待发通知单","type":1,"role":"监造工程师","operatorStrategy":"role","sectionKeys":["notice_ready"],"actions":["submit","reject","transfer","cc","communicate","generateNotice"],"allowReject":true,"deadlineDays":3},{"name":"完成","type":3,"role":"系统","operatorStrategy":"role","sectionKeys":[],"actions":[],"allowReject":false,"deadlineDays":0}],"areaQualityMap":[{"workArea":"试装","staff":["张工","李监造"]},{"workArea":"线圈","staff":["王志嘉","王明洁"]},{"workArea":"电装","staff":["陈卫波","周有幸"]},{"workArea":"电装（试装）","staff":["陈卫波","周有幸"]},{"workArea":"金工","staff":["王监理"]}]}',
'', '0', 'admin', sysdate(), '张工', sysdate(), '提交下达 → 工区待确认 → 待发通知单 → 完成（见证通知单提交后系统自动办结，台账状态同步为「待执行」，无后续审批节点）；工区与质量员对应关系在本流程中维护。')
on duplicate key update flow_name = values(flow_name), form_type = values(form_type), form_key = values(form_key), version = values(version), status = values(status), config_json = values(config_json), update_by = values(update_by), update_time = values(update_time), remark = values(remark);

insert into sys_workflow_config(flow_code, flow_name, form_type, form_key, version, manager_user_id, manager_user_name, status, config_json, config_fingerprint, del_flag, create_by, create_time, update_by, update_time, remark)
values('WF_HDZL', '核电质量计划审批流', @wf_menu_hd_quality, 0, 'v1.4', null, '', 0,
'{"sections":[{"key":"cover","name":"封面信息","required":true},{"key":"process","name":"质量计划明细","required":true},{"key":"change","name":"升版记录","required":false},{"key":"review","name":"评审意见","required":true}],"nodes":[{"nodeCode":"IMPORT_DISTRIBUTION","signMode":0,"name":"导入分发","type":0,"role":"监造工程师","operatorStrategy":"department","operatorRules":[{"scope":"质控部","role":"监造工程师","staff":["张工","李监造"]}],"sectionKeys":["cover","process"],"actions":["submit","withdraw","transfer","communicate","upload"],"allowReject":false,"submitButtonText":"分发至工艺编制","deadlineDays":0},{"nodeCode":"PROCESS_PREPARATION","signMode":0,"name":"工艺编制","type":0,"role":"制造厂接口人","operatorStrategy":"role","sectionKeys":["cover","process","change"],"actions":["submit","withdraw","transfer","communicate","upload"],"allowReject":false,"submitButtonText":"分发至工艺内部编审核","deadlineDays":7},{"nodeCode":"PROCESS_INTERNAL_REVIEW","signMode":0,"name":"工艺内部编审核","type":1,"role":"工艺工程师","operatorStrategy":"department","operatorRules":[{"scope":"工艺部","role":"工艺工程师","staff":["李工艺"]}],"sectionKeys":["review"],"actions":["submit","reject","transfer","communicate","cc"],"allowReject":true,"submitButtonText":"分发至工艺内部编批准","deadlineDays":3},{"nodeCode":"PROCESS_INTERNAL_APPROVAL","signMode":0,"name":"工艺内部编批准","type":1,"role":"部门负责人","operatorStrategy":"department","operatorRules":[{"scope":"工艺部","role":"部门负责人","staff":["王明洁"]}],"sectionKeys":["review"],"actions":["submit","reject","transfer","communicate","cc"],"allowReject":true,"submitButtonText":"分发至质控会签","deadlineDays":3},{"nodeCode":"QUALITY_COUNTERSIGN","signMode":1,"name":"质控会签","type":1,"role":"质量主管","operatorStrategy":"department","operatorRules":[{"scope":"质量管理部","role":"质量主管","staff":["王明洁"]}],"sectionKeys":["review"],"actions":["submit","reject","transfer","addSign","communicate","cc"],"allowReject":true,"submitButtonText":"提交","deadlineDays":3},{"nodeCode":"COMPLETED","name":"完成","type":3,"role":"系统","operatorStrategy":"role","sectionKeys":[],"actions":[],"allowReject":false,"deadlineDays":0}],"areaQualityMap":[]}',
'', '0', 'admin', sysdate(), '张工', sysdate(), '导入分发 → 工艺编制 → 工艺内部编审核 → 工艺内部编批准 → 质控会签 → 完成。')
on duplicate key update flow_name = values(flow_name), form_type = values(form_type), form_key = values(form_key), version = values(version), status = values(status), config_json = values(config_json), update_by = values(update_by), update_time = values(update_time), remark = values(remark);

-- 核电质量计划原型办理人基础数据：部门、角色、用户必须是真实数据，config_json 仅把名称作为展示快照，ID 才是准确引用。
insert into sys_dept(parent_id, ancestors, dept_name, short_name, order_num, leader, phone, email, status, del_flag, create_by, create_time)
select 0, '0', '上海电气电站设备有限公司发电机厂', '发电机厂', 900, 'admin', '', '', '0', '0', 'admin', sysdate()
where not exists (select 1 from sys_dept where dept_name = '上海电气电站设备有限公司发电机厂' and del_flag = '0');

set @wf_company_dept_id := (select dept_id from sys_dept where dept_name = '上海电气电站设备有限公司发电机厂' and del_flag = '0' order by dept_id limit 1);

insert into sys_dept(parent_id, ancestors, dept_name, short_name, order_num, leader, phone, email, status, del_flag, create_by, create_time)
select @wf_company_dept_id, concat('0,', @wf_company_dept_id), seed.dept_name, seed.short_name, seed.order_num, 'admin', '', '', '0', '0', 'admin', sysdate()
from (
  select '测试部门0701062535' dept_name, '测试部门' short_name, 901 order_num union all
  select '质控部', '质控部', 902 union all
  select '工艺部', '工艺部', 903 union all
  select '质量管理部', '质量管理部', 904 union all
  select '生产部', '生产部', 905
) seed
where not exists (select 1 from sys_dept dept_check where dept_check.dept_name = seed.dept_name and dept_check.del_flag = '0');

insert into sys_role(role_name, role_key, role_sort, data_scope, menu_check_strictly, dept_check_strictly, status, del_flag, create_by, create_time, remark)
select seed.role_name, seed.role_key, seed.role_sort, '1', 1, 1, '0', '0', 'admin', sysdate(), '核电质量计划流程办理人角色'
from (
  select '监造工程师' role_name, 'workflow_supervision_engineer' role_key, 101 role_sort union all
  select '制造厂接口人', 'workflow_manufacturer_contact', 105 union all
  select '部门负责人', 'workflow_dept_leader', 106 union all
  select '系统', 'workflow_system', 112 union all
  select '工艺部', 'workflow_process_dept', 114 union all
  select '工艺工程师', 'workflow_process_engineer', 115 union all
  select '质量主管', 'workflow_quality_supervisor', 116
) seed
where not exists (
  select 1 from sys_role role_check
  where role_check.del_flag = '0'
    and (role_check.role_name = seed.role_name or role_check.role_key = seed.role_key)
);

set @wf_dept_quality_control := (select dept_id from sys_dept where dept_name = '质控部' and del_flag = '0' order by dept_id limit 1);
set @wf_dept_process := (select dept_id from sys_dept where dept_name = '工艺部' and del_flag = '0' order by dept_id limit 1);
set @wf_dept_quality_mgmt := (select dept_id from sys_dept where dept_name = '质量管理部' and del_flag = '0' order by dept_id limit 1);
set @wf_role_supervision_engineer := (select role_id from sys_role where role_key = 'workflow_supervision_engineer' and del_flag = '0' order by role_id limit 1);
set @wf_role_manufacturer_contact := (select role_id from sys_role where role_key = 'workflow_manufacturer_contact' and del_flag = '0' order by role_id limit 1);
set @wf_role_process_dept := (select role_id from sys_role where role_key = 'workflow_process_dept' and del_flag = '0' order by role_id limit 1);
set @wf_role_process_engineer := (select role_id from sys_role where role_key = 'workflow_process_engineer' and del_flag = '0' order by role_id limit 1);
set @wf_role_dept_leader := (select role_id from sys_role where role_key = 'workflow_dept_leader' and del_flag = '0' order by role_id limit 1);
set @wf_role_quality_supervisor := (select role_id from sys_role where role_key = 'workflow_quality_supervisor' and del_flag = '0' order by role_id limit 1);

insert into sys_user(employee_no, dept_id, user_name, nick_name, user_type, email, phonenumber, sex, avatar, password, status, active_flag, del_flag, login_ip, login_date, pwd_update_date, create_by, create_time, remark)
select seed.employee_no, seed.dept_id, seed.user_name, seed.nick_name, '00', '', '', '2', '', '$2a$10$7JB720yubVSZvUI0rEqK/.VqGOZTH.ulu33dHOiBE8ByOhJIrdAu2', '0', 'Y', '0', '', null, sysdate(), 'admin', sysdate(), '核电质量计划流程办理人'
from (
  select 'WF001' employee_no, @wf_dept_quality_control dept_id, 'wf_zhanggong' user_name, '张工' nick_name union all
  select 'WF002', @wf_dept_quality_control, 'wf_lijianzao', '李监造' union all
  select 'WF003', @wf_dept_process, 'wf_ligongyi', '李工艺' union all
  select 'WF004', @wf_dept_process, 'wf_wangmingjie', '王明洁'
) seed
where not exists (
  select 1 from sys_user user_check
  where user_check.del_flag = '0'
    and (user_check.user_name = seed.user_name or user_check.nick_name = seed.nick_name)
);

set @wf_user_zhanggong := (select user_id from sys_user where del_flag = '0' and (user_name = 'wf_zhanggong' or nick_name = '张工') order by case when user_name = 'wf_zhanggong' then 0 else 1 end, user_id limit 1);
set @wf_user_lijianzao := (select user_id from sys_user where del_flag = '0' and (user_name = 'wf_lijianzao' or nick_name = '李监造') order by case when user_name = 'wf_lijianzao' then 0 else 1 end, user_id limit 1);
set @wf_user_ligongyi := (select user_id from sys_user where del_flag = '0' and (user_name = 'wf_ligongyi' or nick_name = '李工艺') order by case when user_name = 'wf_ligongyi' then 0 else 1 end, user_id limit 1);
set @wf_user_wangmingjie := (select user_id from sys_user where del_flag = '0' and (user_name = 'wf_wangmingjie' or nick_name = '王明洁') order by case when user_name = 'wf_wangmingjie' then 0 else 1 end, user_id limit 1);

insert ignore into sys_user_role(user_id, role_id) select @wf_user_zhanggong, @wf_role_supervision_engineer where @wf_user_zhanggong is not null and @wf_role_supervision_engineer is not null;
insert ignore into sys_user_role(user_id, role_id) select @wf_user_lijianzao, @wf_role_supervision_engineer where @wf_user_lijianzao is not null and @wf_role_supervision_engineer is not null;
insert ignore into sys_user_role(user_id, role_id) select @wf_user_ligongyi, @wf_role_process_engineer where @wf_user_ligongyi is not null and @wf_role_process_engineer is not null;
insert ignore into sys_user_role(user_id, role_id) select @wf_user_wangmingjie, @wf_role_dept_leader where @wf_user_wangmingjie is not null and @wf_role_dept_leader is not null;
insert ignore into sys_user_role(user_id, role_id) select @wf_user_wangmingjie, @wf_role_quality_supervisor where @wf_user_wangmingjie is not null and @wf_role_quality_supervisor is not null;

update sys_workflow_config
set version = 'v1.4',
    config_fingerprint = 'v1.4:nuclear-quality-plan-submit-buttons',
    config_json = cast(json_object(
      'sections', json_array(
        json_object('key','cover','name','封面信息','required',true),
        json_object('key','process','name','质量计划明细','required',true),
        json_object('key','change','name','升版记录','required',false),
        json_object('key','review','name','评审意见','required',true)
      ),
      'nodes', json_array(
        json_object('nodeCode','IMPORT_DISTRIBUTION','signMode',0,'name','导入分发','type','填报','role','监造工程师','roleId',@wf_role_supervision_engineer,'operatorStrategy','department','operatorRules',json_array(json_object('scope','质控部','scopeId',@wf_dept_quality_control,'role','监造工程师','roleId',@wf_role_supervision_engineer,'staff',json_array('张工','李监造'),'staffIds',json_array(@wf_user_zhanggong,@wf_user_lijianzao))),'sectionKeys',json_array('cover','process'),'actions',json_array('submit','withdraw','transfer','communicate','upload'),'allowReject',false,'submitButtonText','分发至工艺编制','deadlineDays',0),
        json_object('nodeCode','PROCESS_PREPARATION','signMode',0,'name','工艺编制','type','填报','role','制造厂接口人','roleId',@wf_role_manufacturer_contact,'operatorStrategy','role','sectionKeys',json_array('cover','process','change'),'actions',json_array('submit','withdraw','transfer','communicate','upload'),'allowReject',false,'submitButtonText','分发至工艺内部编审核','deadlineDays',7),
        json_object('nodeCode','PROCESS_INTERNAL_REVIEW','signMode',0,'name','工艺内部编审核','type','审批','role','工艺工程师','roleId',@wf_role_process_engineer,'operatorStrategy','department','operatorRules',json_array(json_object('scope','工艺部','scopeId',@wf_dept_process,'role','工艺工程师','roleId',@wf_role_process_engineer,'staff',json_array('李工艺'),'staffIds',json_array(@wf_user_ligongyi))),'sectionKeys',json_array('review'),'actions',json_array('submit','reject','transfer','communicate','cc'),'allowReject',true,'submitButtonText','分发至工艺内部编批准','deadlineDays',3),
        json_object('nodeCode','PROCESS_INTERNAL_APPROVAL','signMode',0,'name','工艺内部编批准','type','审批','role','部门负责人','roleId',@wf_role_dept_leader,'operatorStrategy','department','operatorRules',json_array(json_object('scope','工艺部','scopeId',@wf_dept_process,'role','部门负责人','roleId',@wf_role_dept_leader,'staff',json_array('王明洁'),'staffIds',json_array(@wf_user_wangmingjie))),'sectionKeys',json_array('review'),'actions',json_array('submit','reject','transfer','communicate','cc'),'allowReject',true,'submitButtonText','分发至质控会签','deadlineDays',3),
        json_object('nodeCode','QUALITY_COUNTERSIGN','signMode',1,'name','质控会签','type','审批','role','质量主管','roleId',@wf_role_quality_supervisor,'operatorStrategy','department','operatorRules',json_array(json_object('scope','质量管理部','scopeId',@wf_dept_quality_mgmt,'role','质量主管','roleId',@wf_role_quality_supervisor,'staff',json_array('王明洁'),'staffIds',json_array(@wf_user_wangmingjie))),'sectionKeys',json_array('review'),'actions',json_array('submit','reject','transfer','addSign','communicate','cc'),'allowReject',true,'submitButtonText','提交','deadlineDays',3),
        json_object('nodeCode','COMPLETED','name','完成','type','结束','role','系统','operatorStrategy','role','sectionKeys',json_array(),'actions',json_array(),'allowReject',false,'deadlineDays',0)
      ),
      'areaQualityMap', json_array()
    ) as char),
    update_by = 'admin',
    update_time = sysdate(),
    remark = '导入分发 → 工艺编制 → 工艺内部编审核 → 工艺内部编批准 → 质控会签 → 完成；办理人、部门、角色均使用真实基础数据ID。'
where flow_code = 'WF_HDZL'
  and del_flag = '0';

-- 自查：6条种子流程均启用，且每个关联表单只有1条启用流程
select c.flow_code, c.flow_name, c.form_type, m.menu_name as form_type_name, c.version, c.status
from sys_workflow_config c
left join sys_menu m on c.form_type = m.menu_id
where c.flow_code in ('WF_LXD', 'WF_QMJZ', 'WF_RCA', 'WF_JZTZ', 'WF_JZJH', 'WF_HDZL')
  and c.del_flag = '0'
order by c.flow_code;

select c.form_type, m.menu_name as form_type_name, count(*) enabled_count
from sys_workflow_config c
left join sys_menu m on c.form_type = m.menu_id
where c.status = 0
  and c.del_flag = '0'
group by c.form_type, m.menu_name
having count(*) > 1;

create table if not exists sys_workflow_message (
  message_id bigint not null auto_increment comment 'message id',
  instance_id bigint not null comment 'workflow instance id',
  config_id bigint null comment 'workflow config id',
  form_key int null comment 'business form key',
  business_id bigint null comment 'business primary id',
  business_no varchar(100) null comment 'business no',
  node_round int null comment 'node round',
  node_index int null comment 'node index',
  node_code varchar(100) null comment 'node code',
  node_name varchar(100) null comment 'node name',
  root_message_id bigint null comment 'root communication message id',
  reply_to_message_id bigint null comment 'reply target message id',
  sender_user_id bigint null comment 'sender user id',
  sender_user_name varchar(100) null comment 'sender user name',
  content varchar(1000) not null comment 'message content',
  attachment_json longtext null comment 'attachment json',
  del_flag varchar(20) default '0' comment '删除标记：0未删除，删除后写入本行自增主键值',
  create_by varchar(64) default '' comment 'created by',
  create_time datetime comment 'created time',
  primary key (message_id),
  key idx_wf_message_instance_time (instance_id, create_time, message_id),
  key idx_wf_message_root_time (root_message_id, create_time, message_id),
  key idx_wf_message_business_time (form_key, business_id, create_time),
  key idx_wf_message_sender_time (sender_user_id, create_time)
) engine=InnoDB auto_increment=1 default charset=utf8mb4 comment='workflow communication message';

create table if not exists sys_workflow_message_recipient (
  recipient_id bigint not null auto_increment comment 'message recipient id',
  message_id bigint not null comment 'message id',
  instance_id bigint not null comment 'workflow instance id',
  recipient_user_id bigint not null comment 'recipient user id',
  recipient_user_name varchar(100) null comment 'recipient user name',
  read_status tinyint default 0 comment 'read status 0 unread 1 read',
  notify_time datetime comment 'notify time',
  read_time datetime null comment 'read time',
  del_flag varchar(20) default '0' comment '删除标记：0未删除，删除后写入本行自增主键值',
  create_time datetime comment 'created time',
  primary key (recipient_id),
  unique key uk_wf_message_recipient_user (message_id, recipient_user_id),
  key idx_wf_message_recipient_unread (recipient_user_id, read_status, notify_time),
  key idx_wf_message_recipient_instance (instance_id, recipient_user_id, notify_time)
) engine=InnoDB auto_increment=1 default charset=utf8mb4 comment='workflow communication message recipient';
