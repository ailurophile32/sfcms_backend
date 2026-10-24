-- 仅用于紧随 2026-10-22 关系修复后的人工回滚。
-- 会用执行前快照覆盖相同主键的当前行；若修复后已有新业务写入，必须先人工评估，禁止直接执行。

SET FOREIGN_KEY_CHECKS = 0;
START TRANSACTION;

REPLACE INTO sf_internal_witness_plan SELECT * FROM bak_iwp_relation_20261022_plan;
REPLACE INTO sf_document_archive_package SELECT * FROM bak_iwp_relation_20261022_archive_package;
REPLACE INTO sf_document_archive_point SELECT * FROM bak_iwp_relation_20261022_archive_point;
REPLACE INTO sf_witness_notice SELECT * FROM bak_iwp_relation_20261022_notice;
REPLACE INTO sys_workflow_instance SELECT * FROM bak_iwp_relation_20261022_workflow_instance;
REPLACE INTO sys_workflow_task SELECT * FROM bak_iwp_relation_20261022_workflow_task;
REPLACE INTO sys_workflow_log SELECT * FROM bak_iwp_relation_20261022_workflow_log;
REPLACE INTO sys_workflow_message SELECT * FROM bak_iwp_relation_20261022_workflow_message;
REPLACE INTO sys_workflow_message_recipient SELECT * FROM bak_iwp_relation_20261022_workflow_message_recipient;
REPLACE INTO sys_business_notification SELECT * FROM bak_iwp_relation_20261022_business_notification;

COMMIT;
SET FOREIGN_KEY_CHECKS = 1;

SELECT DATABASE() AS rolled_back_database;
