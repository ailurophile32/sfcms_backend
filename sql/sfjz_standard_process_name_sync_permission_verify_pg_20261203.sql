SELECT current_database(),current_schema();
SELECT menu_id,parent_id,menu_name,menu_type,perms FROM public.sys_menu
WHERE perms='basicSettings:standardProcessTemplate:sync';
SELECT count(*) assigned_roles FROM public.sys_role_menu r JOIN public.sys_menu m ON m.menu_id=r.menu_id
WHERE m.perms='basicSettings:standardProcessTemplate:sync';
