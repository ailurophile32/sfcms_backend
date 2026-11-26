-- 先回退应用；任何手动完成数据（含逻辑删除记录）存在时阻断，避免丢失留痕。
BEGIN;
LOCK TABLE public.sf_nuclear_quality_plan IN ACCESS EXCLUSIVE MODE;
DO $rollback$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='public'
        AND table_name='sf_nuclear_quality_plan' AND column_name='completion_mode') THEN
        IF EXISTS (SELECT 1 FROM public.sf_nuclear_quality_plan WHERE completion_mode<>0
            OR manual_completed_by IS NOT NULL OR manual_completed_name IS NOT NULL OR manual_completed_at IS NOT NULL) THEN
            RAISE EXCEPTION '已有手动完成事实，禁止移除字段；请保留迁移并制定数据保全恢复方案';
        END IF;
    END IF;
END $rollback$;
DELETE FROM public.sys_role_menu WHERE menu_id IN (SELECT menu_id FROM public.sys_menu
    WHERE perms='planManagement:nuclearQualityPlan:manualComplete' AND remark='nuclear-plan-manual-complete-20261126');
DELETE FROM public.sys_menu WHERE perms='planManagement:nuclearQualityPlan:manualComplete'
    AND remark='nuclear-plan-manual-complete-20261126';
ALTER TABLE public.sf_nuclear_quality_plan DROP CONSTRAINT IF EXISTS ck_nuclear_plan_completion_mode,
    DROP COLUMN IF EXISTS completion_mode, DROP COLUMN IF EXISTS manual_completed_by,
    DROP COLUMN IF EXISTS manual_completed_name, DROP COLUMN IF EXISTS manual_completed_at;
COMMIT;
