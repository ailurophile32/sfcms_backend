-- 工作联系单个人办理附件；PostgreSQL。仅交付，执行前核对目标库。
BEGIN;
ALTER TABLE public.sys_workflow_task ADD COLUMN IF NOT EXISTS attachment_json text DEFAULT NULL;
COMMENT ON COLUMN public.sys_workflow_task.attachment_json IS '本次任务办理附件元数据JSON';
COMMIT;
