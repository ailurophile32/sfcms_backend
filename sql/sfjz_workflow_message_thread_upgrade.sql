-- Add stable workflow communication thread fields.
set @ddl := if((select count(*) from information_schema.columns
  where table_schema = database()
    and table_name = 'sys_workflow_message'
    and column_name = 'root_message_id') = 0,
  'alter table sys_workflow_message add column root_message_id bigint null comment ''root communication message id'' after node_name',
  'select 1');
prepare stmt from @ddl;
execute stmt;
deallocate prepare stmt;

set @ddl := if((select count(*) from information_schema.columns
  where table_schema = database()
    and table_name = 'sys_workflow_message'
    and column_name = 'reply_to_message_id') = 0,
  'alter table sys_workflow_message add column reply_to_message_id bigint null comment ''reply target message id'' after root_message_id',
  'select 1');
prepare stmt from @ddl;
execute stmt;
deallocate prepare stmt;

-- Existing messages are independent roots; do not infer replies from sender/recipient/time.
update sys_workflow_message
set root_message_id = message_id
where root_message_id is null
  and del_flag = '0';

set @ddl := if((select count(*) from information_schema.statistics
  where table_schema = database()
    and table_name = 'sys_workflow_message'
    and index_name = 'idx_wf_message_root_time') = 0,
  'alter table sys_workflow_message add index idx_wf_message_root_time (root_message_id, create_time, message_id)',
  'select 1');
prepare stmt from @ddl;
execute stmt;
deallocate prepare stmt;
