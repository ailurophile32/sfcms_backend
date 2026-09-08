-- 登录与主动退出审计：只追加存储、动态菜单。部署前确认目标数据库；不自动赋予普通角色权限。
DROP PROCEDURE IF EXISTS sfjz_auth_audit_upgrade;
DELIMITER $$
CREATE PROCEDURE sfjz_auth_audit_upgrade()
BEGIN
    DECLARE parent_menu BIGINT;
    DECLARE page_menu BIGINT;
    DECLARE next_menu BIGINT;
    DECLARE lock_ok INT DEFAULT 0;
    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        DO RELEASE_LOCK(CONCAT(DATABASE(), ':auth-audit-migration'));
        RESIGNAL;
    END;
    SELECT GET_LOCK(CONCAT(DATABASE(), ':auth-audit-migration'), 10) INTO lock_ok;
    IF lock_ok <> 1 THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '无法获取认证审计迁移锁'; END IF;
    SELECT MIN(menu_id) INTO parent_menu FROM sys_menu WHERE parent_id = 0 AND path = 'system' AND menu_type = 'M' AND del_flag = 0;
    IF parent_menu IS NULL THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '未找到系统管理目录'; END IF;
    IF EXISTS (SELECT 1 FROM sys_menu WHERE (path = 'auth-audit' OR component = 'system/AuthAudit/index'
            OR perms = 'system:authAudit:list')
            AND NOT COALESCE((parent_id = parent_menu AND path = 'auth-audit' AND component = 'system/AuthAudit/index'
                AND perms = 'system:authAudit:list' AND menu_type = 'C' AND remark = 'sfjz-auth-audit-owned'), FALSE))
    THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '日志菜单标识冲突，拒绝覆盖'; END IF;
    IF (SELECT COUNT(*) FROM sys_menu WHERE perms='system:authAudit:list') > 1
       OR (SELECT COUNT(*) FROM sys_menu WHERE perms='system:authAudit:export') > 1
       OR EXISTS (SELECT 1 FROM sys_menu WHERE perms IN ('system:authAudit:list','system:authAudit:export') AND del_flag <> 0)
    THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '日志菜单重复或已软删，请先核对'; END IF;
    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'sys_auth_audit')
       AND ((SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'sys_auth_audit') <> 13
       OR (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'sys_auth_audit'
           AND ((column_name IN ('audit_id','user_id') AND data_type = 'bigint')
             OR (column_name IN ('user_name','nick_name','ip_address') AND data_type='varchar' AND character_maximum_length=64)
             OR (column_name IN ('client_info','failure_reason') AND data_type='varchar' AND character_maximum_length=500)
             OR (column_name='detail' AND data_type='varchar' AND character_maximum_length=2000)
             OR (column_name IN ('event_type','login_method','status') AND column_type='tinyint unsigned')
             OR (column_name IN ('occurred_at','created_at') AND data_type='datetime' AND datetime_precision=3))) <> 13)
    THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '已有认证审计表结构不兼容'; END IF;
    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='sys_auth_audit') AND (
        EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='sys_auth_audit'
            AND (engine <> 'InnoDB' OR table_collation NOT LIKE 'utf8mb4%'))
        OR EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='sys_auth_audit'
            AND is_nullable <> IF(column_name IN ('audit_id','event_type','status','occurred_at','created_at'),'NO','YES'))
        OR NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='sys_auth_audit'
            AND column_name='audit_id' AND extra='auto_increment')
        OR NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='sys_auth_audit'
            AND column_name='created_at' AND UPPER(column_default)='CURRENT_TIMESTAMP(3)')
        OR COALESCE((SELECT GROUP_CONCAT(column_name ORDER BY seq_in_index) FROM information_schema.statistics
            WHERE table_schema=DATABASE() AND table_name='sys_auth_audit' AND index_name='PRIMARY'),'') <> 'audit_id'
        OR COALESCE((SELECT GROUP_CONCAT(column_name ORDER BY seq_in_index) FROM information_schema.statistics
            WHERE table_schema=DATABASE() AND table_name='sys_auth_audit' AND index_name='idx_auth_audit_time'),'') <> 'occurred_at,audit_id'
        OR COALESCE((SELECT GROUP_CONCAT(column_name ORDER BY seq_in_index) FROM information_schema.statistics
            WHERE table_schema=DATABASE() AND table_name='sys_auth_audit' AND index_name='idx_auth_audit_user_time'),'') <> 'user_id,occurred_at,audit_id')
    THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '已有认证审计表约束或索引不兼容'; END IF;
    CREATE TABLE IF NOT EXISTS sys_auth_audit (
        audit_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '审计主键',
        user_id BIGINT NULL COMMENT '用户稳定ID，无法识别时为空',
        user_name VARCHAR(64) NULL COMMENT '事件发生时登录账号或提交账号快照',
        nick_name VARCHAR(64) NULL COMMENT '事件发生时姓名快照',
        event_type TINYINT UNSIGNED NOT NULL COMMENT '事件类型（0登录 1退出）',
        login_method TINYINT UNSIGNED NULL COMMENT '登录方式（0账号密码 1单点登录），未知为空',
        status TINYINT UNSIGNED NOT NULL COMMENT '结果（0成功 1失败）',
        ip_address VARCHAR(64) NULL COMMENT '请求来源IP',
        client_info VARCHAR(500) NULL COMMENT '浏览器及操作系统',
        occurred_at DATETIME(3) NOT NULL COMMENT '事件发生时间（UTC+8）',
        failure_reason VARCHAR(500) NULL COMMENT '失败原因',
        detail VARCHAR(2000) NULL COMMENT '服务端生成的事件说明',
        created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '入库时间',
        PRIMARY KEY (audit_id),
        KEY idx_auth_audit_time (occurred_at, audit_id),
        KEY idx_auth_audit_user_time (user_id, occurred_at, audit_id)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='登录与主动退出审计，只追加';
    START TRANSACTION;
    SELECT MIN(menu_id) INTO page_menu FROM sys_menu WHERE parent_id=parent_menu AND path='auth-audit'
        AND component='system/AuthAudit/index' AND perms='system:authAudit:list' AND remark='sfjz-auth-audit-owned';
    IF page_menu IS NULL THEN
        SELECT COALESCE(MAX(menu_id),0)+1 INTO next_menu FROM sys_menu;
        INSERT INTO sys_menu(menu_id,menu_name,parent_id,order_num,path,component,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time,remark)
        VALUES(next_menu,'日志管理',parent_menu,8,'auth-audit','system/AuthAudit/index',1,0,'C','0','0','system:authAudit:list','history','admin',NOW(),'sfjz-auth-audit-owned');
        SET page_menu=next_menu;
    END IF;
    IF EXISTS (SELECT 1 FROM sys_menu WHERE perms='system:authAudit:export'
        AND NOT COALESCE((parent_id=page_menu AND menu_type='F' AND remark='sfjz-auth-audit-owned'), FALSE))
    THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='导出权限标识冲突，拒绝覆盖'; END IF;
    IF NOT EXISTS (SELECT 1 FROM sys_menu WHERE parent_id=page_menu AND perms='system:authAudit:export' AND menu_type='F' AND remark='sfjz-auth-audit-owned') THEN
        SELECT COALESCE(MAX(menu_id),0)+1 INTO next_menu FROM sys_menu;
        INSERT INTO sys_menu(menu_id,menu_name,parent_id,order_num,path,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time,remark)
        VALUES(next_menu,'日志导出',page_menu,1,'#',1,0,'F','0','0','system:authAudit:export','#','admin',NOW(),'sfjz-auth-audit-owned');
    END IF;
    COMMIT;
    DO RELEASE_LOCK(CONCAT(DATABASE(), ':auth-audit-migration'));
END$$
DELIMITER ;
CALL sfjz_auth_audit_upgrade();
DROP PROCEDURE sfjz_auth_audit_upgrade;
