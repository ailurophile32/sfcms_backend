-- PostgreSQL专用：先关闭HRP写入、确认在途任务结束，并回退到不依赖岗位字段的JAR后执行。
-- 仅回滚结构：岗位表、用户岗位关联和职务原文会被删除，不影响部门/用户主键及其他资料。
-- 这些数据均可通过重新同步HRP恢复；如需保留当次快照，先导出sys_hrp_post及sys_user的post_id、job_title。
BEGIN;
SET LOCAL lock_timeout = '5s';

DO $$
BEGIN
    IF current_database() NOT IN ('sfjzcms', 'sfjzcms_test') THEN
        RAISE EXCEPTION '目标库必须为sfjzcms或sfjzcms_test，当前为%', current_database();
    END IF;
END $$;

ALTER TABLE public.sys_user DROP COLUMN IF EXISTS job_title;
ALTER TABLE public.sys_user DROP COLUMN IF EXISTS post_id;
DROP TABLE IF EXISTS public.sys_hrp_post;

COMMIT;
