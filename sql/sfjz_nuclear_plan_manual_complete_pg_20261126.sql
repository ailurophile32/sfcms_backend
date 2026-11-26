-- 仅交付脚本：核对 PostgreSQL 目标实例、目标库及 public 表结构后执行。
-- 单事务；历史数据沿用 completion_mode=0；不自动向角色或用户授权。
BEGIN;
ALTER TABLE public.sf_nuclear_quality_plan
    ADD COLUMN IF NOT EXISTS completion_mode smallint NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS manual_completed_by bigint,
    ADD COLUMN IF NOT EXISTS manual_completed_name varchar(100),
    ADD COLUMN IF NOT EXISTS manual_completed_at timestamp without time zone;
COMMENT ON COLUMN public.sf_nuclear_quality_plan.completion_mode IS '完成来源：0常规，1手动完成，仅服务端维护';
COMMENT ON COLUMN public.sf_nuclear_quality_plan.manual_completed_by IS '手动完成用户ID，逻辑关联sys_user.user_id';
COMMENT ON COLUMN public.sf_nuclear_quality_plan.manual_completed_name IS '手动完成用户姓名快照';
COMMENT ON COLUMN public.sf_nuclear_quality_plan.manual_completed_at IS '手动完成时间，北京时间';
DO $migration$
DECLARE v_parent bigint; v_menu bigint; v_seq text;
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='public.sf_nuclear_quality_plan'::regclass
        AND conname='ck_nuclear_plan_completion_mode') THEN
        ALTER TABLE public.sf_nuclear_quality_plan ADD CONSTRAINT ck_nuclear_plan_completion_mode
            CHECK (completion_mode IN (0,1) AND (completion_mode=0 OR
                (plan_scope=0 AND status=3 AND manual_completed_by IS NOT NULL AND manual_completed_at IS NOT NULL)));
    END IF;
    LOCK TABLE public.sys_menu IN SHARE ROW EXCLUSIVE MODE;
    IF (SELECT count(*) FROM public.sys_menu WHERE perms='planManagement:nuclearQualityPlan:list' AND menu_type='C') <> 1 THEN
        RAISE EXCEPTION '厂内核电质量计划菜单缺失或不唯一';
    END IF;
    SELECT menu_id INTO v_parent FROM public.sys_menu WHERE perms='planManagement:nuclearQualityPlan:list' AND menu_type='C';
    IF NOT EXISTS (SELECT 1 FROM public.sys_menu WHERE perms='planManagement:nuclearQualityPlan:manualComplete') THEN
        v_seq := pg_get_serial_sequence('public.sys_menu','menu_id');
        IF v_seq IS NOT NULL THEN
            v_menu := nextval(v_seq::regclass);
            WHILE EXISTS (SELECT 1 FROM public.sys_menu WHERE menu_id=v_menu) LOOP v_menu := nextval(v_seq::regclass); END LOOP;
        ELSE
            SELECT coalesce(max(menu_id),0)+1 INTO v_menu FROM public.sys_menu;
        END IF;
        INSERT INTO public.sys_menu(menu_id,menu_name,parent_id,order_num,path,menu_type,visible,status,perms,icon,create_by,create_time,remark)
        VALUES(v_menu,'手动完成',v_parent,90,'','F','0','0','planManagement:nuclearQualityPlan:manualComplete','#','admin',
            clock_timestamp() at time zone 'Asia/Shanghai','nuclear-plan-manual-complete-20261126');
    ELSIF NOT EXISTS (SELECT 1 FROM public.sys_menu WHERE perms='planManagement:nuclearQualityPlan:manualComplete'
            AND parent_id=v_parent AND menu_type='F') THEN
        RAISE EXCEPTION '手动完成权限已存在但归属错误，请先核对';
    END IF;
END $migration$;
COMMIT;
