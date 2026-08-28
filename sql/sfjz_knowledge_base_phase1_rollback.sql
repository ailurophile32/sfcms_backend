-- ----------------------------------------------------------------------
-- 问题知识库一期安全回滚脚本
-- 保护：存在任一业务文档、修订、附件或访问审计时立即中止，不静默丢弃数据。
-- ----------------------------------------------------------------------

DELIMITER $$
DROP PROCEDURE IF EXISTS rollback_sfjz_knowledge_base_phase1$$
CREATE PROCEDURE rollback_sfjz_knowledge_base_phase1()
BEGIN
  DECLARE kb_dict_created tinyint unsigned DEFAULT 0;
  DECLARE kb_form_rule_created tinyint unsigned DEFAULT 0;

  IF (SELECT COUNT(*) FROM sf_kb_document) > 0
     OR (SELECT COUNT(*) FROM sf_kb_document_revision) > 0
     OR (SELECT COUNT(*) FROM sf_kb_attachment) > 0
     OR (SELECT COUNT(*) FROM sf_kb_attachment_access_audit) > 0 THEN
    SIGNAL SQLSTATE '45000'
      SET MESSAGE_TEXT = '知识库已存在业务数据、修订或附件，禁止自动回滚删除表；请先完成数据归档和人工迁移评审';
  END IF;

  SELECT dict_type_created, form_rule_created
    INTO kb_dict_created, kb_form_rule_created
  FROM sf_kb_migration_state
  WHERE migration_key = 'knowledge-base-phase1';

  DELETE rm FROM sys_role_menu rm
  INNER JOIN sys_menu m ON m.menu_id = rm.menu_id
  WHERE m.perms LIKE 'knowledgeBase:%'
     OR (m.path IN ('knowledge-base', 'knowledge-management') AND m.remark LIKE '%知识%');

  DELETE FROM sys_menu WHERE perms LIKE 'knowledgeBase:%';
  DELETE FROM sys_menu WHERE path = 'knowledge-base' AND remark = '问题知识库一期普通文档';
  DELETE FROM sys_menu WHERE path = 'knowledge-management' AND remark = '资料与知识管理目录'
    AND NOT EXISTS (SELECT 1 FROM sys_menu child WHERE child.parent_id = sys_menu.menu_id);

  IF kb_form_rule_created = 1 THEN
    DELETE FROM sys_form_code WHERE rule_code = 'KB_CODE' AND form_type = 7;
  END IF;

  IF kb_dict_created = 1 THEN
    SET @rollback_dict_id := (SELECT dict_id FROM sf_dict_type
      WHERE dict_type = 'knowledge_document_type' LIMIT 1);
    DELETE FROM sf_dict_data WHERE dict_id = @rollback_dict_id;
    DELETE FROM sf_dict_ref WHERE dict_id = @rollback_dict_id;
    DELETE FROM sf_dict_type WHERE dict_id = @rollback_dict_id;
  END IF;

  DROP TABLE sf_kb_attachment_access_audit;
  DROP TABLE sf_kb_attachment;
  DROP TABLE sf_kb_document_tag;
  DROP TABLE sf_kb_document_revision;
  DROP TABLE sf_kb_document;
  DROP TABLE sf_kb_migration_state;
END$$
DELIMITER ;

CALL rollback_sfjz_knowledge_base_phase1();
DROP PROCEDURE rollback_sfjz_knowledge_base_phase1;
