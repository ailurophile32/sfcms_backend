-- 只读核验；检查当前连接，随后核对字段、约束、按钮归属及授权情况。
SELECT current_database(),current_user,inet_server_addr(),inet_server_port();
SELECT column_name,data_type,is_nullable,column_default,character_maximum_length
FROM information_schema.columns WHERE table_schema='public' AND table_name='sf_nuclear_quality_plan'
AND column_name IN ('completion_mode','manual_completed_by','manual_completed_name','manual_completed_at');
SELECT conname,pg_get_constraintdef(oid) FROM pg_constraint
WHERE conrelid='public.sf_nuclear_quality_plan'::regclass AND conname='ck_nuclear_plan_completion_mode';
SELECT menu_id,parent_id,menu_type,menu_name,perms FROM public.sys_menu
WHERE perms='planManagement:nuclearQualityPlan:manualComplete';
SELECT count(*) AS invalid_manual_completion FROM public.sf_nuclear_quality_plan
WHERE completion_mode=1 AND (plan_scope<>0 OR status<>3 OR workflow_instance_id IS NOT NULL
    OR manual_completed_by IS NULL OR manual_completed_at IS NULL);
SELECT m.menu_id,rm.role_id FROM public.sys_menu m LEFT JOIN public.sys_role_menu rm ON rm.menu_id=m.menu_id
WHERE m.perms='planManagement:nuclearQualityPlan:manualComplete';
