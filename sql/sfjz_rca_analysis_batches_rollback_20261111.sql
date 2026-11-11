-- 仅交付：停止新版本写入并确认目标后使用。存在新批数据时拒绝降级，须从备份恢复。
BEGIN;
SET LOCAL lock_timeout = '5s';
LOCK TABLE public.sf_rca_report, public.sys_workflow_task IN ACCESS EXCLUSIVE MODE;
DO $$
DECLARE columns text[];
BEGIN
    SELECT array_agg(a.attname::text ORDER BY k.n) INTO columns
    FROM pg_index i CROSS JOIN LATERAL unnest(i.indkey) WITH ORDINALITY k(attnum,n)
    JOIN pg_attribute a ON a.attrelid=i.indrelid AND a.attnum=k.attnum
    WHERE i.indexrelid=to_regclass('public.uk_sys_workflow_task_user')
      AND i.indrelid='public.sys_workflow_task'::regclass AND i.indisunique
      AND i.indpred IS NULL AND i.indexprs IS NULL;
    IF columns IS DISTINCT FROM ARRAY['instance_id','node_round','record_type','assignee_user_id','notice_kind','rca_analysis_batch_id']
    THEN RAISE EXCEPTION '任务唯一索引与升级结构不符，停止回滚'; END IF;
    IF EXISTS (SELECT 1 FROM public.sys_workflow_task WHERE rca_analysis_batch_id <> 0)
       OR EXISTS (SELECT 1 FROM public.sf_rca_report WHERE nullif(trim(form_json),'') IS NOT NULL
          AND jsonb_path_exists(nullif(trim(form_json),'')::jsonb, '$.**.invitationBatches[*] ? (@.batchId > 0)'))
    THEN RAISE EXCEPTION '存在新分析批次，禁止丢失批次身份的回滚'; END IF;
END $$;
-- 仅还原兼容批次 0 的旧邀请语义；业务意见、附件和任务事实保持原样。
UPDATE public.sf_rca_report
SET form_json = jsonb_set(form_json::jsonb, '{analysis}',
    ((form_json::jsonb->'analysis') - 'invitationBatches') || jsonb_build_object(
      'analysisInvited', EXISTS (SELECT 1 FROM jsonb_array_elements(form_json::jsonb#>'{analysis,invitationBatches}') b
                                 WHERE (b->>'status')::int IN (1,2)),
      'participants', (SELECT coalesce(jsonb_agg(r - 'invitationBatchId' ORDER BY n),'[]'::jsonb)
          FROM jsonb_array_elements(form_json::jsonb#>'{analysis,participants}') WITH ORDINALITY p(r,n))))::text
WHERE nullif(trim(form_json),'')::jsonb#>'{analysis,invitationBatches}' IS NOT NULL;
DROP INDEX public.uk_sys_workflow_task_user;
CREATE UNIQUE INDEX uk_sys_workflow_task_user ON public.sys_workflow_task
    (instance_id, node_round, record_type, assignee_user_id, notice_kind);
ALTER TABLE public.sys_workflow_task DROP COLUMN rca_analysis_batch_id;
COMMIT;
