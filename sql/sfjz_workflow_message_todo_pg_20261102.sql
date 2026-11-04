-- PostgreSQL：沟通接收记录独立办理，不写入流程办理任务。
-- 先升级数据库再部署应用；回退应用时保留新增列和回复事实，禁止删除真实沟通数据。
BEGIN;
ALTER TABLE sys_workflow_message_recipient ADD COLUMN IF NOT EXISTS handle_status smallint;
ALTER TABLE sys_workflow_message_recipient ADD COLUMN IF NOT EXISTS handle_time timestamp without time zone;
ALTER TABLE sys_workflow_message_recipient ADD COLUMN IF NOT EXISTS reply_message_id bigint;

-- 仅初始化尚未迁移的行，重复执行不能把新版本中“已读未回复”的待办误归档。
UPDATE sys_workflow_message_recipient r
SET handle_status = CASE WHEN r.read_status = 1 THEN 1
                        WHEN EXISTS (SELECT 1 FROM sys_workflow_instance i WHERE i.instance_id = r.instance_id
                                     AND (i.instance_status <> 0 OR i.del_flag <> '0')) THEN 2 ELSE 0 END,
    handle_time = CASE WHEN r.read_status = 1 THEN coalesce(r.read_time, r.notify_time, r.create_time, localtimestamp)
                       WHEN EXISTS (SELECT 1 FROM sys_workflow_instance i WHERE i.instance_id = r.instance_id
                                    AND (i.instance_status <> 0 OR i.del_flag <> '0'))
                       THEN coalesce((SELECT i.update_time FROM sys_workflow_instance i WHERE i.instance_id = r.instance_id), localtimestamp)
                       ELSE NULL END
WHERE r.handle_status IS NULL;

ALTER TABLE sys_workflow_message_recipient ALTER COLUMN handle_status SET DEFAULT 0;
ALTER TABLE sys_workflow_message_recipient ALTER COLUMN handle_status SET NOT NULL;
COMMENT ON COLUMN sys_workflow_message_recipient.handle_status IS '沟通办理状态：0待回复、1已办理、2流程结束归档';
COMMENT ON COLUMN sys_workflow_message_recipient.handle_time IS '本人回复完成或流程结束归档时间；历史已读沿用阅读时间';
COMMENT ON COLUMN sys_workflow_message_recipient.reply_message_id IS '实际完成本条待办的回复消息ID；历史已读及自动归档为空';
CREATE INDEX IF NOT EXISTS idx_wf_message_recipient_handle
 ON sys_workflow_message_recipient(recipient_user_id, handle_status, notify_time DESC, recipient_id DESC)
 WHERE del_flag = '0';
COMMIT;
