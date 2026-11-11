-- PostgreSQL专用：先关闭HRP写入、确认在途任务结束，并回退到不依赖该字段的JAR后执行。
-- 仅回滚结构，不删除或重建部门/用户。字段中的HRP关联会丢失，已写入业务数据须靠备份恢复。
-- 若之后再次启用新版，必须先恢复这些外部码关联，不能把已有自动同步部门当成全新部门导入。
BEGIN;
SET LOCAL lock_timeout = '5s';

DO $$
BEGIN
    IF current_database() NOT IN ('sfjzcms', 'sfjzcms_test') THEN
        RAISE EXCEPTION '目标库必须为sfjzcms或sfjzcms_test，当前为%', current_database();
    END IF;
END $$;

DROP INDEX IF EXISTS public.uk_sys_dept_hrp_dept_code;
ALTER TABLE public.sys_dept DROP COLUMN IF EXISTS hrp_dept_code;

COMMIT;
