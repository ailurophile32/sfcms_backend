-- 仅交付脚本。先停用新版入口并备份数据库、新增质控关系和流程定义，再回退应用版本。
-- 本脚本不转换新版产生的通知/实例；已有新版业务数据时须从备份整体恢复，不能只回退表结构。
-- 非空质控关系阻止删除；确认导出备份并按授权清空后才能执行。
BEGIN;
DO $$
BEGIN
    IF to_regclass('public.sf_work_area_quality_user') IS NOT NULL THEN
        IF EXISTS (SELECT 1 FROM public.sf_work_area_quality_user) THEN
            RAISE EXCEPTION '质控配置非空，请先备份并按授权清空后再回滚';
        END IF;
    END IF;
END $$;
DROP TABLE IF EXISTS public.sf_work_area_quality_user;
COMMENT ON COLUMN public.sf_witness_notice.stage IS '阶段（0见证通知信息录入 1客户出席人员安排 2内部出席人员安排 3见证执行信息录入 4审核关闭 5完成）';
COMMENT ON COLUMN public.sf_witness_notice.progress IS '流程进度（0、20、40、60、80、100）';
COMMIT;
