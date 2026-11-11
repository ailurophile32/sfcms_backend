-- 仅交付：连接目标确认后先执行验证脚本，再由部署人员执行；不修改历史业务 JSON。
BEGIN;
SET LOCAL lock_timeout = '5s';
LOCK TABLE public.sys_workflow_task IN ACCESS EXCLUSIVE MODE;
DO $$
DECLARE columns text[];
BEGIN
    SELECT array_agg(a.attname::text ORDER BY k.n) INTO columns
    FROM pg_index i CROSS JOIN LATERAL unnest(i.indkey) WITH ORDINALITY k(attnum,n)
    JOIN pg_attribute a ON a.attrelid=i.indrelid AND a.attnum=k.attnum
    WHERE i.indexrelid=to_regclass('public.uk_sys_workflow_task_user')
      AND i.indrelid='public.sys_workflow_task'::regclass AND i.indisunique
      AND i.indpred IS NULL AND i.indexprs IS NULL;
    IF columns IS DISTINCT FROM ARRAY['instance_id','node_round','record_type','assignee_user_id','notice_kind']
       AND columns IS DISTINCT FROM ARRAY['instance_id','node_round','record_type','assignee_user_id','notice_kind','rca_analysis_batch_id']
    THEN RAISE EXCEPTION '任务唯一索引与已确认结构不同，停止升级'; END IF;
END $$;
ALTER TABLE public.sys_workflow_task
    ADD COLUMN IF NOT EXISTS rca_analysis_batch_id bigint NOT NULL DEFAULT 0;
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='public'
        AND table_name='sys_workflow_task' AND column_name='rca_analysis_batch_id'
        AND data_type='bigint' AND is_nullable='NO' AND column_default IN ('0','0::bigint'))
    THEN RAISE EXCEPTION '批次列类型、默认值或非空约束不匹配，停止升级'; END IF;
END $$;
COMMENT ON COLUMN public.sys_workflow_task.rca_analysis_batch_id
    IS 'RCA 分析邀请批次 ID，0 为历史或非分析邀请任务';
DROP INDEX public.uk_sys_workflow_task_user;
CREATE UNIQUE INDEX uk_sys_workflow_task_user ON public.sys_workflow_task
    (instance_id, node_round, record_type, assignee_user_id, notice_kind, rca_analysis_batch_id);
COMMIT;
