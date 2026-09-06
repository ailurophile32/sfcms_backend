-- 用户表格滚动偏好升级。先升级数据库，再部署后端与前端；不迁移浏览器本地偏好。
-- 复用 uk_user_table_column_preference(user_id, table_name, column_key)，不初始化用户数据。
SET @sfjz_scroll_column_exists = (
    SELECT COUNT(*) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'sys_user_table_column_preference'
      AND column_name = 'scroll_mode'
);
SET @sfjz_scroll_ddl = IF(@sfjz_scroll_column_exists = 0,
    'ALTER TABLE sys_user_table_column_preference ADD COLUMN scroll_mode TINYINT NULL DEFAULT NULL COMMENT ''个人滚动偏好：0表格内滚动，1页面整体滚动；仅__table_preference__保留记录使用''',
    'SELECT ''scroll_mode already exists'' AS migration_status');
PREPARE sfjz_scroll_stmt FROM @sfjz_scroll_ddl;
EXECUTE sfjz_scroll_stmt;
DEALLOCATE PREPARE sfjz_scroll_stmt;

-- 验证列定义；保留记录按用户和表格唯一，不参与真实列配置。
SHOW COLUMNS FROM sys_user_table_column_preference LIKE 'scroll_mode';
