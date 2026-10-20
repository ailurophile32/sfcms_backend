-- 问题知识库热门搜索安全回滚，MySQL 8.0+。
-- 优先回滚应用并保留统计表。此脚本默认拒绝删除已有表。
-- 只有确认表由本次升级创建时，才在同一会话先执行：SET @sf_kb_hot_search_owned = 1;
-- 即使声明归属，非空表仍拒绝删除；须先导出备份并另行评审统计数据处置。
-- 已按30天保留期物理清理的数据只能从备份恢复。
DELIMITER $$
DROP PROCEDURE IF EXISTS rollback_sfjz_knowledge_hot_search$$
CREATE PROCEDURE rollback_sfjz_knowledge_hot_search()
BEGIN
  IF EXISTS (SELECT 1 FROM information_schema.tables
             WHERE table_schema = DATABASE() AND table_name = 'sf_kb_search_daily') THEN
    IF COALESCE(@sf_kb_hot_search_owned, 0) <> 1 THEN
      SIGNAL SQLSTATE '45000'
        SET MESSAGE_TEXT = '未声明统计表归属，禁止删除；请核对是否由本次升级创建';
    END IF;
    IF EXISTS (SELECT 1 FROM sf_kb_search_daily LIMIT 1) THEN
      SIGNAL SQLSTATE '45000'
        SET MESSAGE_TEXT = '已有搜索统计，禁止自动删除；请先备份并评审数据处置';
    END IF;
    DROP TABLE sf_kb_search_daily;
  END IF;
END$$
DELIMITER ;

CALL rollback_sfjz_knowledge_hot_search();
DROP PROCEDURE IF EXISTS rollback_sfjz_knowledge_hot_search;
SET @sf_kb_hot_search_owned = NULL;
