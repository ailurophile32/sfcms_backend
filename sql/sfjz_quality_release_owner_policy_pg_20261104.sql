-- 质量监装放行台账负责人策略：先升级数据库，再发布应用。
-- 分别连接 sfjzcms、sfjzcms_clean、sfjzcms_test 执行；不回填存量实例。
BEGIN;
ALTER TABLE public.sf_quality_monitor_release
    ADD COLUMN IF NOT EXISTS supervision_agreement_id bigint DEFAULT NULL;
COMMENT ON COLUMN public.sf_quality_monitor_release.supervision_agreement_id IS '发起时关联的监造协议台账ID，历史实例不回填';
CREATE INDEX IF NOT EXISTS idx_qmr_supervision_agreement
    ON public.sf_quality_monitor_release(supervision_agreement_id)
    WHERE del_flag = '0' AND supervision_agreement_id IS NOT NULL;
ALTER TABLE public.sys_workflow_task
    ADD COLUMN IF NOT EXISTS notice_enabled smallint NOT NULL DEFAULT 1;
COMMENT ON COLUMN public.sys_workflow_task.notice_enabled IS '是否展示待办及发送提醒（0否 1是），不参与办理权限校验';
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid = 'public.sys_workflow_task'::regclass
        AND conname = 'ck_workflow_task_notice_enabled') THEN
        ALTER TABLE public.sys_workflow_task ADD CONSTRAINT ck_workflow_task_notice_enabled
            CHECK (notice_enabled IN (0, 1));
    END IF;
END $$;
-- 复用原通知版本触发器：隐藏任务只更新内容版本；提醒只给可见接收人，提升B时激活提醒。
CREATE OR REPLACE FUNCTION public.sfjz_task_notification_version()
 RETURNS trigger
 LANGUAGE plpgsql
 SET search_path TO 'public', 'pg_catalog'
AS $function$
BEGIN
  IF TG_OP='INSERT' THEN
    IF NEW.notify_status=1 THEN
      INSERT INTO public.sys_notification_user_state(user_id,content_version,attention_version,create_time,update_time)
      VALUES(NEW.assignee_user_id,1,CASE WHEN NEW.task_status=0 AND NEW.notice_enabled=1 THEN 1 ELSE 0 END,date_trunc('second',statement_timestamp()),date_trunc('second',statement_timestamp()))
      ON CONFLICT(user_id) DO UPDATE SET content_version=sys_notification_user_state.content_version+1,
        attention_version=sys_notification_user_state.attention_version+EXCLUDED.attention_version,
        update_time=date_trunc('second',statement_timestamp());
    END IF;
  ELSIF OLD.assignee_user_id IS DISTINCT FROM NEW.assignee_user_id
     OR OLD.task_status IS DISTINCT FROM NEW.task_status
     OR OLD.read_status IS DISTINCT FROM NEW.read_status
     OR OLD.notify_status IS DISTINCT FROM NEW.notify_status
     OR OLD.notice_enabled IS DISTINCT FROM NEW.notice_enabled
     OR OLD.deadline_remind_stage IS DISTINCT FROM NEW.deadline_remind_stage THEN
    INSERT INTO public.sys_notification_user_state(user_id,content_version,attention_version,create_time,update_time)
    VALUES(OLD.assignee_user_id,1,0,date_trunc('second',statement_timestamp()),date_trunc('second',statement_timestamp()))
    ON CONFLICT(user_id) DO UPDATE SET content_version=sys_notification_user_state.content_version+1,update_time=date_trunc('second',statement_timestamp());
    INSERT INTO public.sys_notification_user_state(user_id,content_version,attention_version,create_time,update_time)
    VALUES(NEW.assignee_user_id,1,
      CASE WHEN NEW.task_status=0 AND NEW.notify_status=1 AND NEW.notice_enabled=1 AND
        (OLD.assignee_user_id IS DISTINCT FROM NEW.assignee_user_id OR OLD.notify_status=0 OR OLD.notice_enabled=0 OR NEW.deadline_remind_stage>OLD.deadline_remind_stage)
      THEN 1 ELSE 0 END,date_trunc('second',statement_timestamp()),date_trunc('second',statement_timestamp()))
    ON CONFLICT(user_id) DO UPDATE SET content_version=sys_notification_user_state.content_version+1,
      attention_version=sys_notification_user_state.attention_version+EXCLUDED.attention_version,
      update_time=date_trunc('second',statement_timestamp());
  END IF;
  RETURN NEW;
END $function$;

COMMIT;

-- 核验字段、默认值、约束和索引；存量任务应保持 notice_enabled=1。
SELECT current_database(), table_name, column_name, data_type, is_nullable, column_default
FROM information_schema.columns WHERE table_schema='public'
  AND (table_name, column_name) IN (('sf_quality_monitor_release','supervision_agreement_id'),
                                  ('sys_workflow_task','notice_enabled'));
SELECT indexname, indexdef FROM pg_indexes WHERE schemaname='public' AND indexname='idx_qmr_supervision_agreement';
SELECT conname, pg_get_constraintdef(oid) FROM pg_constraint
WHERE conrelid='public.sys_workflow_task'::regclass AND conname='ck_workflow_task_notice_enabled';

-- 回滚脚本：sfjz_quality_release_owner_policy_rollback_pg_20261104.sql。
-- 回滚：必须先备份关联字段、任务notice_enabled和包含qualityReleaseOwners的实例快照。
-- 已产生新规则实例时，旧应用无法维护动态替补和隐藏待办，不得直接回退应用继续办理；
-- 应先停止这些实例的写操作并完成数据恢复/兼容部署，再回退应用。
-- 禁止单独删除字段；必须使用回滚脚本先恢复通知版本函数，再移除新字段与索引。
