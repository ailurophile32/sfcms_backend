-- Roll back workflow communication thread fields.
set @ddl := if((select count(*) from information_schema.statistics
  where table_schema = database()
    and table_name = 'sys_workflow_message'
    and index_name = 'idx_wf_message_root_time') > 0,
  'alter table sys_workflow_message drop index idx_wf_message_root_time',
  'select 1');
prepare stmt from @ddl;
execute stmt;
deallocate prepare stmt;

set @ddl := if((select count(*) from information_schema.columns
  where table_schema = database()
    and table_name = 'sys_workflow_message'
    and column_name = 'reply_to_message_id') > 0,
  'alter table sys_workflow_message drop column reply_to_message_id',
  'select 1');
prepare stmt from @ddl;
execute stmt;
deallocate prepare stmt;

set @ddl := if((select count(*) from information_schema.columns
  where table_schema = database()
    and table_name = 'sys_workflow_message'
    and column_name = 'root_message_id') > 0,
  'alter table sys_workflow_message drop column root_message_id',
  'select 1');
prepare stmt from @ddl;
execute stmt;
deallocate prepare stmt;
