-- 表格默认设置与用户列偏好：工单 01 升级脚本
-- 目标：创建系统默认和用户个人稀疏覆盖表；不初始化列数据，不迁移旧 /column/* 数据。

CREATE TABLE IF NOT EXISTS sys_table_column_default (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    table_name VARCHAR(128) NOT NULL COMMENT '前端注册表中的稳定表格标识',
    column_key VARCHAR(128) NOT NULL COMMENT '同一表格内稳定且唯一的列标识',
    column_width INT NULL COMMENT '默认列宽，NULL表示不覆盖代码默认',
    column_visible CHAR(1) NULL COMMENT '默认显隐：1显示、0隐藏、NULL不覆盖',
    column_position VARCHAR(8) NULL COMMENT '默认固定位置：left、none、right、NULL不覆盖',
    column_order INT NULL COMMENT '默认列顺序，NULL表示不覆盖',
    create_by VARCHAR(64) DEFAULT '' COMMENT '创建人',
    create_time DATETIME NULL COMMENT '创建时间',
    update_by VARCHAR(64) DEFAULT '' COMMENT '更新人',
    update_time DATETIME NULL COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_table_column_default (table_name, column_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='表格列系统默认稀疏覆盖';

CREATE TABLE IF NOT EXISTS sys_user_table_column_preference (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    user_id BIGINT NOT NULL COMMENT '用户主键',
    table_name VARCHAR(128) NOT NULL COMMENT '前端注册表中的稳定表格标识',
    column_key VARCHAR(128) NOT NULL COMMENT '同一表格内稳定且唯一的列标识',
    column_width INT NULL COMMENT '个人列宽，NULL表示不覆盖系统默认',
    column_visible CHAR(1) NULL COMMENT '个人显隐：1显示、0隐藏、NULL不覆盖',
    column_position VARCHAR(8) NULL COMMENT '个人固定位置：left、none、right、NULL不覆盖',
    column_order INT NULL COMMENT '个人列顺序，NULL表示不覆盖',
    create_by VARCHAR(64) DEFAULT '' COMMENT '创建人',
    create_time DATETIME NULL COMMENT '创建时间',
    update_by VARCHAR(64) DEFAULT '' COMMENT '更新人',
    update_time DATETIME NULL COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_table_column_preference (user_id, table_name, column_key),
    KEY idx_user_table_column_preference (user_id, table_name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户表格列个人偏好稀疏覆盖';
