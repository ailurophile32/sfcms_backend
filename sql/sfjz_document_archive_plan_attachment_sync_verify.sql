-- PostgreSQL；只读核验。升级和回滚均先核对库名、schema。
SELECT current_database(), current_schema(), version();
SELECT column_name, data_type, character_maximum_length, is_nullable, column_default, collation_name
FROM information_schema.columns
WHERE table_schema = 'public' AND table_name = 'sf_document_archive_attachment'
  AND column_name = 'source_storage_name';
SELECT indexname, indexdef FROM pg_indexes
WHERE schemaname = 'public' AND tablename = 'sf_document_archive_attachment'
  AND indexname = 'uk_sf_daa_point_source_active';
-- 升级后执行：应无重复、无脱离见证点目录的来源记录；不要求历史行回填。
SELECT point_id, source_storage_name, count(*)
FROM public.sf_document_archive_attachment
WHERE del_flag = '0' AND source_storage_name IS NOT NULL
GROUP BY point_id, source_storage_name HAVING count(*) > 1;
SELECT a.attachment_id FROM public.sf_document_archive_attachment a
LEFT JOIN public.sf_document_archive_point p ON p.point_id = a.point_id
WHERE a.source_storage_name IS NOT NULL
  AND (p.point_id IS NULL OR p.package_id <> a.package_id OR p.internal_plan_id IS NULL);
