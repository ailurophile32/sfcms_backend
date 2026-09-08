-- 回滚仅关闭入口和调度，不删除通知审计数据，也不回退兼容列。
DELETE FROM sys_menu
WHERE perms IN (
  'system:notificationSetting:edit',
  'system:notificationSetting:reset',
  'system:notificationSetting:view'
);

UPDATE sys_notification_rule
SET enabled_flag = 0, update_by = 'rollback', update_time = NOW();

DROP TRIGGER IF EXISTS trg_workflow_task_notification_insert;
DROP TRIGGER IF EXISTS trg_workflow_task_notification_update;
