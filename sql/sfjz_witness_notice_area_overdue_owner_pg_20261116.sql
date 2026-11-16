-- PostgreSQL：见证通知“见证通知信息录入（工区填写）”逾期后通知监造协议负责人 A。
-- 执行范围：分别连接已确认的目标库执行；本脚本只初始化通知规则和邮件模板，不修改表结构。
-- 部署顺序：先执行本脚本，再发布包含 WITNESS_NOTICE_AREA_OVERDUE 规则的后端。
-- 幂等性：已存在规则或模板时保留现有配置，不覆盖管理员修改。

BEGIN;

INSERT INTO sys_notification_rule
    (rule_code, rule_name, rule_type, enabled_flag, version,
     create_by, update_by, remark)
VALUES
    ('WITNESS_NOTICE_AREA_OVERDUE', '见证通知工区逾期通知负责人A', 1, 1, 0,
     'migration_20261116', 'migration_20261116', '见证通知工区填写节点逾期后，只读通知监造协议台账负责人A')
ON CONFLICT (rule_code) DO NOTHING;

INSERT INTO sys_mail_template
    (mail_type, subject_template, body_template, card_fields, cta_text,
     default_subject, default_body, default_card_fields, default_cta,
     version, create_by, update_by, del_flag)
VALUES
    (16, '[逾期] 见证通知 {{业务单号}} 工区填写已逾期',
     E'{{收件人}}，您好：\n{{事项摘要}}', '[0,1,4]', '在 CMS 查看',
     '[逾期] 见证通知 {{业务单号}} 工区填写已逾期',
     E'{{收件人}}，您好：\n{{事项摘要}}', '[0,1,4]', '在 CMS 查看',
     1, 'migration_20261116', 'migration_20261116', '0')
ON CONFLICT (mail_type, del_flag) DO NOTHING;

COMMIT;

-- 核验：规则应启用，且恰有一份未删除的类型 16 邮件模板。
SELECT current_database() AS database_name, rule_code, rule_name, enabled_flag, remark
FROM sys_notification_rule
WHERE rule_code = 'WITNESS_NOTICE_AREA_OVERDUE';

SELECT current_database() AS database_name, mail_type, subject_template, body_template,
       card_fields, cta_text, version, del_flag
FROM sys_mail_template
WHERE mail_type = 16 AND del_flag = '0';
