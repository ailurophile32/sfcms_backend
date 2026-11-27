-- 仅交付脚本：核对 PostgreSQL 目标实例、目标库及 public.sys_mail_template 表结构后执行。
-- 范围：为全部邮件模板增加 theme_color / default_theme_color 两列，并按默认规则初始化存量模板：
--   mail_type = 8（待办临期）初始化为 '#c25700'，其余有效模板初始化为 '#1f3a68'。
-- 幂等性：重复执行不会覆盖管理员已保存的自定义 theme_color，不递增 version，不改动历史 sys_mail_task 快照。
-- 回滚脚本：sfjz_mail_template_theme_color_pg_20261127_rollback.sql
-- 核验脚本：sfjz_mail_template_theme_color_pg_20261127_verify.sql
BEGIN;

ALTER TABLE public.sys_mail_template
    ADD COLUMN IF NOT EXISTS theme_color varchar(7) DEFAULT NULL,
    ADD COLUMN IF NOT EXISTS default_theme_color varchar(7) DEFAULT NULL;

COMMENT ON COLUMN public.sys_mail_template.theme_color IS '模板主题色（#rrggbb十六进制小写，NULL表示回退默认样式）';
COMMENT ON COLUMN public.sys_mail_template.default_theme_color IS '默认模板主题色（#rrggbb十六进制小写，用于恢复默认）';

DO $migration$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM pg_constraint
        WHERE conrelid = 'public.sys_mail_template'::regclass
          AND conname = 'ck_sys_mail_template_theme_color'
    ) THEN
        ALTER TABLE public.sys_mail_template
            ADD CONSTRAINT ck_sys_mail_template_theme_color
            CHECK (
                (theme_color IS NULL OR theme_color ~ '^#[0-9a-f]{6}$')
                AND (default_theme_color IS NULL OR default_theme_color ~ '^#[0-9a-f]{6}$')
            );
    END IF;
END $migration$;

UPDATE public.sys_mail_template
SET default_theme_color = CASE WHEN mail_type = 8 THEN '#c25700' ELSE '#1f3a68' END,
    theme_color = COALESCE(
        NULLIF(lower(trim(theme_color)), ''),
        CASE WHEN mail_type = 8 THEN '#c25700' ELSE '#1f3a68' END
    )
WHERE del_flag = '0'
  AND (
      default_theme_color IS DISTINCT FROM CASE WHEN mail_type = 8 THEN '#c25700' ELSE '#1f3a68' END
      OR theme_color IS NULL
      OR trim(theme_color) = ''
  );

COMMIT;
