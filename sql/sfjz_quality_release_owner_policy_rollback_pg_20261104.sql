-- 手工回滚：先停止新规则写入并备份关联字段、任务提醒标记与实例快照。
-- 逐库执行；不删除流程、任务或历史日志；存在新规则在途实例时主动拒绝。
BEGIN;
DO $$ BEGIN
    IF EXISTS (SELECT 1 FROM public.sys_workflow_instance WHERE del_flag='0' AND instance_status=0
        AND form_key=2 AND jsonb_exists(config_snapshot::jsonb,'qualityReleaseOwners')) THEN
        RAISE EXCEPTION '仍存在台账负责人规则在途实例，禁止回滚，请先完成兼容处理';
    END IF;
END $$;
-- 先恢复不依赖notice_enabled的原函数，才可删除字段。
CREATE OR REPLACE FUNCTION public.sfjz_task_notification_version()
 RETURNS trigger
 LANGUAGE plpgsql
 SET search_path TO 'public', 'pg_catalog'
AS $function$
BEGIN
  IF TG_OP='INSERT' THEN
    IF NEW.notify_status=1 THEN
      INSERT INTO public.sys_notification_user_state(user_id,content_version,attention_version,create_time,update_time)
      VALUES(NEW.assignee_user_id,1,CASE WHEN NEW.task_status=0 THEN 1 ELSE 0 END,date_trunc('second',statement_timestamp()),date_trunc('second',statement_timestamp()))
      ON CONFLICT(user_id) DO UPDATE SET content_version=sys_notification_user_state.content_version+1,
        attention_version=sys_notification_user_state.attention_version+EXCLUDED.attention_version,
        update_time=date_trunc('second',statement_timestamp());
    END IF;
  ELSIF OLD.assignee_user_id IS DISTINCT FROM NEW.assignee_user_id
     OR OLD.task_status IS DISTINCT FROM NEW.task_status
     OR OLD.read_status IS DISTINCT FROM NEW.read_status
     OR OLD.notify_status IS DISTINCT FROM NEW.notify_status
     OR OLD.deadline_remind_stage IS DISTINCT FROM NEW.deadline_remind_stage THEN
    INSERT INTO public.sys_notification_user_state(user_id,content_version,attention_version,create_time,update_time)
    VALUES(OLD.assignee_user_id,1,0,date_trunc('second',statement_timestamp()),date_trunc('second',statement_timestamp()))
    ON CONFLICT(user_id) DO UPDATE SET content_version=sys_notification_user_state.content_version+1,update_time=date_trunc('second',statement_timestamp());
    INSERT INTO public.sys_notification_user_state(user_id,content_version,attention_version,create_time,update_time)
    VALUES(NEW.assignee_user_id,1,
      CASE WHEN NEW.task_status=0 AND NEW.notify_status=1 AND
        (OLD.assignee_user_id IS DISTINCT FROM NEW.assignee_user_id OR OLD.notify_status=0 OR NEW.deadline_remind_stage>OLD.deadline_remind_stage)
      THEN 1 ELSE 0 END,date_trunc('second',statement_timestamp()),date_trunc('second',statement_timestamp()))
    ON CONFLICT(user_id) DO UPDATE SET content_version=sys_notification_user_state.content_version+1,
      attention_version=sys_notification_user_state.attention_version+EXCLUDED.attention_version,
      update_time=date_trunc('second',statement_timestamp());
  END IF;
  RETURN NEW;
END $function$;

DROP INDEX IF EXISTS public.idx_qmr_supervision_agreement;
ALTER TABLE public.sf_quality_monitor_release DROP COLUMN IF EXISTS supervision_agreement_id;
ALTER TABLE public.sys_workflow_task DROP CONSTRAINT IF EXISTS ck_workflow_task_notice_enabled;
ALTER TABLE public.sys_workflow_task DROP COLUMN IF EXISTS notice_enabled;
COMMIT;
