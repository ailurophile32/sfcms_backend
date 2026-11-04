-- 监造协议台账：新增表单维护的监理联系方式（PostgreSQL）。
-- 显式连接 sfjzcms、sfjzcms_clean、sfjzcms_test 后分别执行；不回填历史数据，不新增索引。
BEGIN;
ALTER TABLE public.sf_supervision_agreement
    ADD COLUMN IF NOT EXISTS supervisor_contact varchar(100) DEFAULT NULL;
COMMENT ON COLUMN public.sf_supervision_agreement.supervisor_contact IS '监理联系方式';
COMMIT;

-- 执行后核验：应为 character varying(100)、可空、无非空默认值，注释为“监理联系方式”。
SELECT current_database() AS database_name, c.column_name, c.data_type,
       c.character_maximum_length, c.is_nullable, c.column_default,
       col_description('public.sf_supervision_agreement'::regclass, a.attnum) AS column_comment
FROM information_schema.columns c
JOIN pg_attribute a ON a.attrelid = 'public.sf_supervision_agreement'::regclass
                   AND a.attname = c.column_name
WHERE c.table_schema = 'public' AND c.table_name = 'sf_supervision_agreement'
  AND c.column_name = 'supervisor_contact';

-- 回滚：先回退应用，并导出 agreement_id、supervisor_contact 备份后，才可手工执行：
-- ALTER TABLE public.sf_supervision_agreement DROP COLUMN IF EXISTS supervisor_contact;
