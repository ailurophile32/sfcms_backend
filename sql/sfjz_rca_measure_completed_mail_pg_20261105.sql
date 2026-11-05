-- PostgreSQL：RCA 单条纠正措施完成通知使用专用邮件类型 15。
-- 分别连接 sfjzcms、sfjzcms_clean、sfjzcms_test 执行；不改表、不回填历史完成措施。
-- 重复执行保留已有模板（含管理员修改）；先初始化模板，再部署支持类型 15 的应用。
-- 回退应用时保留模板与已产生的通知/邮件历史，无需删除数据。
BEGIN;

INSERT INTO sys_mail_template
    (mail_type, subject_template, body_template, card_fields, cta_text,
     default_subject, default_body, default_card_fields, default_cta,
     version, create_by, update_by, del_flag)
VALUES
    (15, '[通知] RCA {{业务单号}} 纠正措施已完成',
     E'{{收件人}}，您好：\n{{事项摘要}}', '[0,1]', '在 CMS 查看',
     '[通知] RCA {{业务单号}} 纠正措施已完成',
     E'{{收件人}}，您好：\n{{事项摘要}}', '[0,1]', '在 CMS 查看',
     1, 'system', 'system', '0')
ON CONFLICT (mail_type, del_flag) DO NOTHING;

COMMIT;

-- 核验：每库恰有一份未删除的类型 15 模板，默认正文含事项摘要。
SELECT current_database() AS database_name, mail_type, subject_template,
       body_template, card_fields, default_body, version, del_flag
FROM sys_mail_template WHERE mail_type = 15 AND del_flag = '0';
