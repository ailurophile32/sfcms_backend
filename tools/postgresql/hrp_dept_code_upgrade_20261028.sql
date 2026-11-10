-- PostgreSQL专用：HRP自动组织同步，不改变任何部门/用户主键。
-- 先连接目标sfjzcms数据库并备份，再执行本脚本，最后部署支持该字段的新JAR。
BEGIN;
SET LOCAL lock_timeout = '5s';

DO $$
BEGIN
    IF current_database() NOT IN ('sfjzcms', 'sfjzcms_test') THEN
        RAISE EXCEPTION '目标库必须为sfjzcms或sfjzcms_test，当前为%', current_database();
    END IF;
    IF to_regclass('public.sys_dept') IS NULL THEN
        RAISE EXCEPTION 'public.sys_dept不存在，请先核对目标数据库';
    END IF;
END $$;

ALTER TABLE public.sys_dept ADD COLUMN IF NOT EXISTS hrp_dept_code varchar(64);
COMMENT ON COLUMN public.sys_dept.hrp_dept_code IS 'HRP组织编码；同步定位原部门并保留dept_id，人工组织可为空';

-- 活动组织的外部编码唯一；NULL允许人工组织暂不绑定。逻辑删除组织由应用明确拦截重建。
CREATE UNIQUE INDEX IF NOT EXISTS uk_sys_dept_hrp_dept_code
    ON public.sys_dept (hrp_dept_code)
    WHERE hrp_dept_code IS NOT NULL AND del_flag = '0';

COMMIT;

-- 只读验收：字段应可空，索引应为unique且valid、ready均为true。
SELECT column_name, data_type, character_maximum_length, is_nullable
FROM information_schema.columns
WHERE table_schema = 'public' AND table_name = 'sys_dept' AND column_name = 'hrp_dept_code';

SELECT c.relname AS index_name, i.indisunique, i.indisvalid, i.indisready
FROM pg_index i JOIN pg_class c ON c.oid = i.indexrelid
WHERE i.indexrelid = to_regclass('public.uk_sys_dept_hrp_dept_code');
