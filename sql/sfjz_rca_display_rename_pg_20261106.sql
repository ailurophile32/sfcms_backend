-- PostgreSQL：RCA 显示名统一为“意见整改单”，新取号改用 YJZGD 前缀并续号。
-- 分别连接 sfjzcms、sfjzcms_clean、sfjzcms_test 执行；执行前按主键备份以下配置字段。
-- 不改业务单号、历史通知/日志/邮件、用户正文、发布快照或实例快照，不重新发布流程。
-- 回滚：仅按执行前备份逐行恢复本脚本修改的名称、前缀、模板；禁止回退流水号、周期，
-- 禁止全库反向替换“意见整改单”。新环境从历史快照装载后也需执行本脚本。
BEGIN;
SET LOCAL lock_timeout = '5s';
SET LOCAL statement_timeout = '30s';
SET LOCAL search_path = pg_catalog, public;

DO $$
BEGIN
    IF current_database() NOT IN ('sfjzcms', 'sfjzcms_clean', 'sfjzcms_test') THEN
        RAISE EXCEPTION '非授权目标数据库：%', current_database();
    END IF;
END $$;

-- 与取号使用同一规则行锁；不覆盖 current_seq/current_period，避免并发取号丢失。
SELECT rule_id FROM sys_form_code WHERE form_type = 3 AND del_flag = '0' FOR UPDATE;

DROP TABLE IF EXISTS pg_temp.rca_code_before;
CREATE TEMP TABLE rca_code_before ON COMMIT DROP AS
SELECT rule_id, rule_code, seq_length, reset_cycle, start_seq, current_seq,
       current_period, legacy_enabled, legacy_template, status, del_flag
FROM sys_form_code WHERE form_type = 3 AND del_flag = '0';

-- 仅转换指定配置字段中的业务名称，保留 RCA_CODE、规则编码和 RCA-GEN-001 等旧单号。
CREATE OR REPLACE FUNCTION pg_temp.rca_display_name(source text)
RETURNS text LANGUAGE sql IMMUTABLE STRICT AS $$
    SELECT regexp_replace(
        regexp_replace(source COLLATE "C", '(?<![A-Za-z0-9_.])RCA[[:space:]]*报告', '意见整改单', 'g'),
        '(?<![A-Za-z0-9_.])RCA(?![A-Za-z0-9_.-])', '意见整改单', 'g');
$$;

UPDATE sys_menu SET menu_name = pg_temp.rca_display_name(menu_name)
WHERE (perms LIKE 'planManagement:rca:%' OR component = 'planManagement/rca/index')
  AND menu_name IS DISTINCT FROM pg_temp.rca_display_name(menu_name);

UPDATE sys_form_code
SET rule_name = '意见整改单编号', prefix = 'YJZGD',
    template = CASE WHEN template COLLATE "C" ~ '^RCA(?![A-Za-z0-9_])'
                    THEN regexp_replace(template COLLATE "C", '^RCA', '{PREFIX}') ELSE template END
WHERE form_type = 3 AND del_flag = '0'
  AND (rule_name IS DISTINCT FROM '意见整改单编号' OR prefix IS DISTINCT FROM 'YJZGD'
       OR template COLLATE "C" ~ '^RCA(?![A-Za-z0-9_])');

UPDATE sf_dict_data d SET dict_label = '意见整改单案例'
FROM sf_dict_type t
WHERE d.dict_id = t.dict_id AND t.dict_type = 'knowledge_document_type'
  AND d.dict_value = '0' AND d.dict_label IS DISTINCT FROM '意见整改单案例';

UPDATE sys_workflow_config SET flow_name = pg_temp.rca_display_name(flow_name)
WHERE form_key = 3 AND flow_name IS DISTINCT FROM pg_temp.rca_display_name(flow_name);

-- 系统列显示名优先于代码默认标题；保留管理员设置的列宽、顺序及用户个人偏好。
UPDATE sys_table_column_default SET display_name = pg_temp.rca_display_name(display_name)
WHERE ((table_name IN ('plan-rca', 'overlay-statistics-rca') AND column_key = 'reportNo')
       OR (table_name IN ('knowledge-base-documents', 'knowledge-base-document-archive')
           AND column_key IN ('rcaNo', 'rcaStatus')))
  AND display_name IS DISTINCT FROM pg_temp.rca_display_name(display_name);

UPDATE sys_notification_rule SET rule_name = pg_temp.rca_display_name(rule_name)
WHERE rule_code IN ('RCA_ANALYSIS_FILL_TIMEOUT', 'RCA_MEASURE_FILL_TIMEOUT')
  AND rule_name IS DISTINCT FROM pg_temp.rca_display_name(rule_name);

-- 模板包含管理员自定义内容：只换固定业务词，不重置模板、不变更历史投递或待发邮件。
UPDATE sys_mail_template
SET subject_template = pg_temp.rca_display_name(subject_template),
    body_template = pg_temp.rca_display_name(body_template),
    default_subject = pg_temp.rca_display_name(default_subject),
    default_body = pg_temp.rca_display_name(default_body)
WHERE mail_type IN (2, 14, 15)
  AND (subject_template IS DISTINCT FROM pg_temp.rca_display_name(subject_template)
       OR body_template IS DISTINCT FROM pg_temp.rca_display_name(body_template)
       OR default_subject IS DISTINCT FROM pg_temp.rca_display_name(default_subject)
       OR default_body IS DISTINCT FROM pg_temp.rca_display_name(default_body));

DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM rca_code_before b JOIN sys_form_code c USING (rule_id)
        WHERE ROW(b.rule_code, b.seq_length, b.reset_cycle, b.start_seq, b.current_seq,
                  b.current_period, b.legacy_enabled, b.legacy_template, b.status, b.del_flag)
           IS DISTINCT FROM
              ROW(c.rule_code, c.seq_length, c.reset_cycle, c.start_seq, c.current_seq,
                  c.current_period, c.legacy_enabled, c.legacy_template, c.status, c.del_flag)
    ) THEN
        RAISE EXCEPTION '编码规则的计数、周期或兼容配置发生意外变化';
    END IF;
    IF EXISTS (
        SELECT 1 FROM sys_form_code WHERE form_type = 3 AND del_flag = '0'
          AND (prefix IS DISTINCT FROM 'YJZGD' OR rule_name <> '意见整改单编号'
               OR (template NOT LIKE '{PREFIX}%' AND template NOT LIKE 'YJZGD%'))
    ) THEN
        RAISE EXCEPTION '意见整改单编码规则未使用开头前缀，请核对自定义模板';
    END IF;
END $$;

SELECT current_database() AS database_name, rule_id, rule_code, rule_name, template,
       prefix, current_seq, current_period, status
FROM sys_form_code WHERE form_type = 3 AND del_flag = '0';
COMMIT;
