-- 先回退应用版本；有个人附件数据时拒绝删列，须先备份并制定恢复方案。
BEGIN;
LOCK TABLE public.sys_workflow_task IN ACCESS EXCLUSIVE MODE;
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public'
               AND table_name = 'sys_workflow_task' AND column_name = 'attachment_json') THEN
        IF EXISTS (SELECT 1 FROM public.sys_workflow_task
                   WHERE attachment_json IS NOT NULL AND btrim(attachment_json) NOT IN ('', '[]')) THEN
            RAISE EXCEPTION '存在任务办理附件，禁止删除 attachment_json；请先备份并确认恢复方案';
        END IF;
        ALTER TABLE public.sys_workflow_task DROP COLUMN attachment_json;
    END IF;
END $$;
COMMIT;
