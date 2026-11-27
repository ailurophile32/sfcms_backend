-- PostgreSQL 回滚脚本：移除 sys_mail_template 的 theme_color 与 default_theme_color 字段。
-- 执行顺序：先回退应用到不支持主题色的版本，再执行本脚本；已生成的 sys_mail_task.body_html 历史快照不受影响。
-- 安全守卫：若存在管理员已保存的非默认自定义主题色，脚本将中止执行以防误丢配置。
-- 若确认放弃自定义颜色，请先执行导出备份（SELECT mail_type, theme_color FROM public.sys_mail_template WHERE del_flag = '0';），
-- 再将非默认记录重置为 default_theme_color 后重跑本脚本。
BEGIN;

LOCK TABLE public.sys_mail_template IN ACCESS EXCLUSIVE MODE;

DO $rollback$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM information_schema.columns
        WHERE table_schema = 'public'
          AND table_name = 'sys_mail_template'
          AND column_name = 'theme_color'
    ) THEN
        IF EXISTS (
            SELECT 1
            FROM public.sys_mail_template
            WHERE del_flag = '0'
              AND theme_color IS NOT NULL
              AND theme_color IS DISTINCT FROM default_theme_color
        ) THEN
            RAISE EXCEPTION '存在已自定义的邮件模板主题色，禁止直接删列；请先备份并确认重置后再执行回滚';
        END IF;
    END IF;
END $rollback$;

ALTER TABLE public.sys_mail_template
    DROP CONSTRAINT IF EXISTS ck_sys_mail_template_theme_color,
    DROP COLUMN IF EXISTS theme_color,
    DROP COLUMN IF EXISTS default_theme_color;

COMMIT;
