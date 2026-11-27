-- 只读核验脚本：检查当前连接目标，核对字段、约束及有效模板的默认主题色初始化结果。
SELECT current_database() AS database_name,
       current_user AS db_user,
       inet_server_addr() AS server_addr,
       inet_server_port() AS server_port;

SELECT column_name, data_type, is_nullable, column_default, character_maximum_length
FROM information_schema.columns
WHERE table_schema = 'public'
  AND table_name = 'sys_mail_template'
  AND column_name IN ('theme_color', 'default_theme_color')
ORDER BY column_name;

SELECT conname, pg_get_constraintdef(oid) AS constraint_def
FROM pg_constraint
WHERE conrelid = 'public.sys_mail_template'::regclass
  AND conname = 'ck_sys_mail_template_theme_color';

SELECT count(*) AS invalid_or_missing_theme_color_count
FROM public.sys_mail_template
WHERE del_flag = '0'
  AND (
      theme_color IS NULL
      OR default_theme_color IS NULL
      OR theme_color !~ '^#[0-9a-f]{6}$'
      OR default_theme_color !~ '^#[0-9a-f]{6}$'
      OR default_theme_color <> CASE WHEN mail_type = 8 THEN '#c25700' ELSE '#1f3a68' END
  );

SELECT mail_type, theme_color, default_theme_color, version
FROM public.sys_mail_template
WHERE del_flag = '0'
ORDER BY mail_type;
