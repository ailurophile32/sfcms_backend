set names utf8mb4;

-- Workbench summary upgrade. Idempotent for existing workflow databases.
set @ddl := if((select count(*) from information_schema.columns
  where table_schema = database()
    and table_name = 'sys_workflow_task'
    and column_name = 'notify_time') = 0,
  'alter table sys_workflow_task add column notify_time datetime default null comment ''待办通知时间'' after operate_time',
  'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;

set @ddl := if((select count(*) from information_schema.columns
  where table_schema = database()
    and table_name = 'sys_workflow_task'
    and column_name = 'read_status') = 0,
  'alter table sys_workflow_task add column read_status tinyint unsigned not null default 0 comment ''通知阅读状态（0未读 1已读）'' after notify_time',
  'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;

set @ddl := if((select count(*) from information_schema.columns
  where table_schema = database()
    and table_name = 'sys_workflow_task'
    and column_name = 'read_time') = 0,
  'alter table sys_workflow_task add column read_time datetime default null comment ''通知阅读时间'' after read_status',
  'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;

set @ddl := if((select count(*) from information_schema.columns
  where table_schema = database()
    and table_name = 'sys_workflow_task'
    and column_name = 'form_key') = 0,
  'alter table sys_workflow_task add column form_key tinyint unsigned null comment ''业务表单编码，冗余自流程实例用于待办统计'' after read_time',
  'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;

set @ddl := if((select count(*) from information_schema.columns
  where table_schema = database()
    and table_name = 'sys_workflow_task'
    and column_name = 'due_time') = 0,
  'alter table sys_workflow_task add column due_time datetime default null comment ''计划办结时间，按节点 deadlineDays 派生用于逾期统计'' after form_key',
  'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;

set @ddl := if((select count(*) from information_schema.statistics
    where table_schema = database()
      and table_name = 'sys_workflow_task'
      and index_name = 'idx_workflow_task_notice') = 0,
  'alter table sys_workflow_task add key idx_workflow_task_notice (assignee_user_id, task_status, read_status, notify_time)',
  'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;

set @ddl := if((select count(*) from information_schema.columns
  where table_schema = database()
    and table_name = 'sys_workflow_task'
    and column_name in ('assignee_user_id','record_type','del_flag','task_status','form_key','notify_time')) = 6
  and (select count(*) from information_schema.statistics
    where table_schema = database()
      and table_name = 'sys_workflow_task'
      and index_name = 'idx_workflow_task_summary_form_notify') = 0,
  'alter table sys_workflow_task add key idx_workflow_task_summary_form_notify (assignee_user_id, record_type, del_flag, task_status, form_key, notify_time)',
  'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;

set @ddl := if((select count(*) from information_schema.columns
  where table_schema = database()
    and table_name = 'sys_workflow_task'
    and column_name in ('assignee_user_id','record_type','del_flag','task_status','form_key','operate_time')) = 6
  and (select count(*) from information_schema.statistics
    where table_schema = database()
      and table_name = 'sys_workflow_task'
      and index_name = 'idx_workflow_task_summary_form_done') = 0,
  'alter table sys_workflow_task add key idx_workflow_task_summary_form_done (assignee_user_id, record_type, del_flag, task_status, form_key, operate_time)',
  'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;

set @ddl := if((select count(*) from information_schema.columns
  where table_schema = database()
    and table_name = 'sys_workflow_task'
    and column_name in ('assignee_user_id','record_type','del_flag','task_status','due_time')) = 5
  and (select count(*) from information_schema.statistics
    where table_schema = database()
      and table_name = 'sys_workflow_task'
      and index_name = 'idx_workflow_task_summary_due') = 0,
  'alter table sys_workflow_task add key idx_workflow_task_summary_due (assignee_user_id, record_type, del_flag, task_status, due_time)',
  'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;

-- Backfill old workflow tasks so notification and summary queries see them.
update sys_workflow_task set notify_time = create_time where notify_time is null;

update sys_workflow_task t
join sys_workflow_instance i on i.instance_id = t.instance_id
set t.form_key = i.form_key
where t.form_key is null and i.form_key is not null;

update sys_workflow_task t
join sys_workflow_instance i on i.instance_id = t.instance_id
set t.due_time = case
    when coalesce(cast(nullif(json_unquote(json_extract(i.config_snapshot, concat('$.nodes[', t.node_index, '].deadlineDays'))), '') as unsigned), 0) > 0
    then date_add(coalesce(t.notify_time, t.create_time), interval cast(nullif(json_unquote(json_extract(i.config_snapshot, concat('$.nodes[', t.node_index, '].deadlineDays'))), '') as unsigned) day)
    else null
  end
where t.due_time is null and i.config_snapshot is not null;
