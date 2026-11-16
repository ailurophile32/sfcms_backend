-- PostgreSQL：回退见证通知工区逾期通知负责人 A。
-- 本脚本停止后续生成、解决当前开放通知，并逻辑删除类型 16 的活动模板。
-- 已经发送的邮件任务和已关闭业务通知属于审计历史，不物理删除；因此历史投递不可完全抹除。

BEGIN;

UPDATE sys_business_notification
SET notification_status = 2,
    close_reason = '见证通知工区逾期负责人A通知功能已回退',
    close_time = (date_trunc('second', statement_timestamp())::timestamp),
    update_by = 'rollback',
    update_time = (date_trunc('second', statement_timestamp())::timestamp)
WHERE rule_code = 'WITNESS_NOTICE_AREA_OVERDUE'
  AND notification_status IN (0, 1)
  AND EXISTS (
      SELECT 1
      FROM sys_notification_rule r
      WHERE r.rule_code = 'WITNESS_NOTICE_AREA_OVERDUE'
        AND r.create_by = 'migration_20261116'
  );

DELETE FROM sys_notification_rule
WHERE rule_code = 'WITNESS_NOTICE_AREA_OVERDUE'
  AND create_by = 'migration_20261116';

UPDATE sys_mail_template
SET del_flag = CAST(template_id AS varchar),
    update_by = 'rollback',
    update_time = (date_trunc('second', statement_timestamp())::timestamp)
WHERE mail_type = 16 AND del_flag = '0'
  AND create_by = 'migration_20261116';

COMMIT;

-- 核验：本迁移创建的活动规则和模板应为 0；历史通知和邮件投递记录保留。
-- 若目标库原先已有同编码规则，规则及其开放通知按设计保留，不要求下面第二项为 0。
SELECT COUNT(*) AS migration_rule_count
FROM sys_notification_rule
WHERE rule_code = 'WITNESS_NOTICE_AREA_OVERDUE'
  AND create_by = 'migration_20261116';

SELECT COUNT(*) AS preserved_or_open_notification_count
FROM sys_business_notification
WHERE rule_code = 'WITNESS_NOTICE_AREA_OVERDUE' AND notification_status IN (0, 1);

SELECT COUNT(*) AS migration_active_template_count
FROM sys_mail_template
WHERE mail_type = 16 AND del_flag = '0'
  AND create_by = 'migration_20261116';
