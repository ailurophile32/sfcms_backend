-- 回滚前停止新版偏好写入并备份该表；完成后部署旧版前后端。
-- 只物理删除表格级保留记录，保留所有真实列偏好。滚动选择需从备份恢复。
DELETE FROM sys_user_table_column_preference WHERE column_key = '__table_preference__';
SET @sfjz_scroll_column_exists = (
    SELECT COUNT(*) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'sys_user_table_column_preference'
      AND column_name = 'scroll_mode'
);
SET @sfjz_scroll_ddl = IF(@sfjz_scroll_column_exists > 0,
    'ALTER TABLE sys_user_table_column_preference DROP COLUMN scroll_mode',
    'SELECT ''scroll_mode already removed'' AS migration_status');
PREPARE sfjz_scroll_stmt FROM @sfjz_scroll_ddl;
EXECUTE sfjz_scroll_stmt;
DEALLOCATE PREPARE sfjz_scroll_stmt;
