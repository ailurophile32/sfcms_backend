-- PostgreSQL：工作联系单第1节点信息录入发起通知（涉及事业部负责人）使用专用邮件类型 17。
-- 不改表、不回填历史工作联系单；重复执行幂等，保留管理员已修改模板。
-- 执行顺序：先执行本脚本初始化模板，再部署支持邮件类型 17 的后端应用。
-- 回滚脚本：sfjz_work_contact_dept_head_mail_pg_20261126_rollback.sql
BEGIN;

INSERT INTO sys_mail_template
    (mail_type, subject_template, body_template, card_fields, cta_text,
     default_subject, default_body, default_card_fields, default_cta,
     version, create_by, update_by, del_flag)
VALUES
    (17,
     '[通知] {{业务类型}} {{业务单号}} 已发起',
     E'{{收件人}}，您好：\n您负责的事业部有新的工作联系单已发起，请及时查看。',
     '[0,1,3]',
     '在 CMS 查看',
     '[通知] {{业务类型}} {{业务单号}} 已发起',
     E'{{收件人}}，您好：\n您负责的事业部有新的工作联系单已发起，请及时查看。',
     '[0,1,3]',
     '在 CMS 查看',
     1, 'system', 'system', '0')
ON CONFLICT (mail_type, del_flag) DO NOTHING;

COMMIT;

-- 核验：目标库恰有一份未删除的类型 17 模板，卡片包含业务单号(0)、事项摘要/标题(1)、发起人(3)。
SELECT current_database() AS database_name, mail_type, subject_template,
       body_template, card_fields, cta_text, version, del_flag
FROM sys_mail_template
WHERE mail_type = 17 AND del_flag = '0';
