-- The latest master already uses this column, but the captured development
-- catalog predates sql/sfjz_knowledge_witness_notice_lookup_upgrade.sql.
-- Only the target is upgraded. Preserve every original column during backfill.
ALTER TABLE public.sf_kb_document DISABLE TRIGGER USER;
ALTER TABLE public.sf_kb_document ADD COLUMN IF NOT EXISTS plan_process varchar(100);
COMMENT ON COLUMN public.sf_kb_document.plan_process IS '见证工序名称或字典值';
UPDATE public.sf_kb_document d SET plan_process = nullif(btrim(r.process_name),'')
FROM public.sf_rca_report r
WHERE r.report_id=d.rca_report_id AND r.del_flag='0' AND d.del_flag='0'
  AND d.plan_process IS NULL AND nullif(btrim(r.process_name),'') IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_kb_witness_lookup
  ON public.sf_kb_document(del_flag,plan_process,witness_point,product_type);
ALTER TABLE public.sf_kb_document ENABLE TRIGGER USER;
