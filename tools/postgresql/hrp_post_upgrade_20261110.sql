-- PostgreSQL专用：HRP岗位同步。岗位只由HRP同步维护，不提供人工维护入口。
-- 依赖hrp_dept_code_upgrade_20261028.sql已执行。先备份并执行本脚本，再部署支持岗位的新JAR。
BEGIN;
SET LOCAL lock_timeout = '5s';

DO $$
BEGIN
    IF current_database() NOT IN ('sfjzcms', 'sfjzcms_test') THEN
        RAISE EXCEPTION '目标库必须为sfjzcms或sfjzcms_test，当前为%', current_database();
    END IF;
    IF to_regclass('public.sys_user') IS NULL OR to_regclass('public.sys_dept') IS NULL THEN
        RAISE EXCEPTION 'public.sys_user或public.sys_dept不存在，请先核对目标数据库';
    END IF;
    -- 已存在同名表时必须是本脚本创建的结构，不能静默沿用旧表。
    IF to_regclass('public.sys_hrp_post') IS NOT NULL AND NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = 'public' AND table_name = 'sys_hrp_post' AND column_name = 'hrp_post_code') THEN
        RAISE EXCEPTION 'public.sys_hrp_post已存在但结构不符，请人工核对';
    END IF;
END $$;

CREATE TABLE IF NOT EXISTS public.sys_hrp_post (
    post_id        bigserial    PRIMARY KEY,
    hrp_post_code  varchar(64)  NOT NULL,
    post_name      varchar(100) NOT NULL,
    hrp_dept_code  varchar(64),
    dept_id        bigint,
    status         char(1)      NOT NULL DEFAULT '0',
    create_by      varchar(64)  DEFAULT '',
    create_time    timestamp    DEFAULT current_timestamp,
    update_by      varchar(64)  DEFAULT '',
    update_time    timestamp    DEFAULT current_timestamp
);
COMMENT ON TABLE public.sys_hrp_post IS 'HRP岗位；仅由HRP同步新增或原位更新，post_id保持稳定';
COMMENT ON COLUMN public.sys_hrp_post.hrp_post_code IS 'HRP岗位编码（postCode），按字符串保存保留前导零';
COMMENT ON COLUMN public.sys_hrp_post.hrp_dept_code IS 'HRP返回的岗位所属组织编码（deptId）原值';
COMMENT ON COLUMN public.sys_hrp_post.dept_id IS '按HRP组织编码匹配到的本地部门，匹配不到时为空';
COMMENT ON COLUMN public.sys_hrp_post.status IS '0正常 1停用（HRP isDelete=1）';

CREATE UNIQUE INDEX IF NOT EXISTS uk_sys_hrp_post_code ON public.sys_hrp_post (hrp_post_code);

ALTER TABLE public.sys_user ADD COLUMN IF NOT EXISTS post_id bigint;
ALTER TABLE public.sys_user ADD COLUMN IF NOT EXISTS job_title varchar(100);
COMMENT ON COLUMN public.sys_user.post_id IS 'HRP岗位（sys_hrp_post.post_id），HRP同步维护';
COMMENT ON COLUMN public.sys_user.job_title IS 'HRP职务原文，HRP同步维护';

COMMIT;

-- 只读验收：表、唯一索引、两个用户字段均应存在，索引unique/valid/ready为true。
SELECT table_name, column_name, data_type, character_maximum_length, is_nullable
FROM information_schema.columns
WHERE table_schema = 'public'
  AND ((table_name = 'sys_user' AND column_name IN ('post_id', 'job_title'))
       OR (table_name = 'sys_hrp_post' AND column_name IN ('post_id', 'hrp_post_code', 'post_name', 'dept_id')))
ORDER BY table_name, column_name;

SELECT c.relname AS index_name, i.indisunique, i.indisvalid, i.indisready
FROM pg_index i JOIN pg_class c ON c.oid = i.indexrelid
WHERE i.indexrelid = to_regclass('public.uk_sys_hrp_post_code');
