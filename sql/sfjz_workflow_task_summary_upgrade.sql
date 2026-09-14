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
  'alter table sys_workflow_task add column due_time datetime default null comment ''逾期开始时间，按待办发出时间和节点办理时限派生'' after form_key',
  'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;

set @ddl := if((select count(*) from information_schema.columns
  where table_schema = database()
    and table_name = 'sys_workflow_task'
    and column_name = 'notify_status') = 0,
  'alter table sys_workflow_task add column notify_status tinyint unsigned not null default 1 comment ''0待激活 1已激活'' after notify_time',
  'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;

set @ddl := if((select count(*) from information_schema.columns
  where table_schema = database()
    and table_name = 'sys_workflow_task'
    and column_name = 'due_soon_time') = 0,
  'alter table sys_workflow_task add column due_soon_time datetime default null comment ''临期开始时间，按待办发出时间、节点办理时限和临期提前天数派生'' after due_time',
  'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;

set @ddl := if((select count(*) from information_schema.columns
  where table_schema = database()
    and table_name = 'sys_workflow_task'
    and column_name = 'deadline_remind_stage') = 0,
  'alter table sys_workflow_task add column deadline_remind_stage tinyint unsigned not null default 0 comment ''0未临期 1临期 2逾期'' after due_soon_time',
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
    and column_name in ('assignee_user_id','record_type','del_flag','task_status','notify_status','deadline_remind_stage','due_soon_time','due_time','task_id')) = 9
  and (select count(*) from information_schema.statistics
    where table_schema = database()
      and table_name = 'sys_workflow_task'
      and index_name = 'idx_workflow_task_user_deadline') = 0,
  'alter table sys_workflow_task add key idx_workflow_task_user_deadline (assignee_user_id, record_type, del_flag, task_status, notify_status, deadline_remind_stage, due_soon_time, due_time, task_id)',
  'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;

set @ddl := if((select count(*) from information_schema.columns
  where table_schema = database()
    and table_name = 'sys_workflow_task'
    and column_name in ('notify_status','task_status','record_type','del_flag','due_soon_time','due_time','task_id')) = 7
  and (select count(*) from information_schema.statistics
    where table_schema = database()
      and table_name = 'sys_workflow_task'
      and index_name = 'idx_workflow_task_refresh_due_soon') = 0,
  'alter table sys_workflow_task add key idx_workflow_task_refresh_due_soon (notify_status, task_status, record_type, del_flag, due_soon_time, due_time, task_id)',
  'select 1');
prepare stmt from @ddl; execute stmt; deallocate prepare stmt;

set @ddl := if((select count(*) from information_schema.columns
  where table_schema = database()
    and table_name = 'sys_workflow_task'
    and column_name in ('notify_status','task_status','record_type','del_flag','due_time','task_id')) = 6
  and (select count(*) from information_schema.statistics
    where table_schema = database()
      and table_name = 'sys_workflow_task'
      and index_name = 'idx_workflow_task_refresh_due') = 0,
  'alter table sys_workflow_task add key idx_workflow_task_refresh_due (notify_status, task_status, record_type, del_flag, due_time, task_id)',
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
