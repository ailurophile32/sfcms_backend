-- PostgreSQL；先回退应用到不读写 source_storage_name 的版本，再执行本脚本。
-- 执行前核对获授权的目标库及 public schema，并备份附件ID与来源字段。
-- 移除来源字段不会恢复已删除的副本，也不会删除新增副本；来源关联需通过备份恢复。
BEGIN;
DROP INDEX IF EXISTS public.uk_sf_daa_point_source_active;
ALTER TABLE public.sf_document_archive_attachment DROP COLUMN IF EXISTS source_storage_name;
COMMIT;
