-- 先回退/停止认证审计应用代码，再执行本脚本。保留 sys_auth_audit 及列偏好，不丢失已产生的留痕。
-- 本脚本只物理移除本迁移拥有的菜单及纯角色菜单关联；不删除任何审计记录。
DROP PROCEDURE IF EXISTS sfjz_auth_audit_rollback;
DELIMITER $$
CREATE PROCEDURE sfjz_auth_audit_rollback()
BEGIN
    DECLARE page_menu BIGINT;
    DECLARE lock_ok INT DEFAULT 0;
    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        DO RELEASE_LOCK(CONCAT(DATABASE(), ':auth-audit-migration'));
        RESIGNAL;
    END;
    SELECT GET_LOCK(CONCAT(DATABASE(), ':auth-audit-migration'), 10) INTO lock_ok;
    IF lock_ok <> 1 THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '无法获取认证审计迁移锁'; END IF;
    START TRANSACTION;
    IF (SELECT COUNT(*) FROM sys_menu WHERE path='auth-audit' AND component='system/AuthAudit/index'
        AND perms='system:authAudit:list' AND remark='sfjz-auth-audit-owned') > 1
    THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='日志菜单重复，拒绝回滚'; END IF;
    SELECT MIN(menu_id) INTO page_menu FROM sys_menu WHERE path='auth-audit'
      AND component='system/AuthAudit/index' AND perms='system:authAudit:list' AND remark='sfjz-auth-audit-owned';
    IF page_menu IS NOT NULL THEN
        IF EXISTS (SELECT 1 FROM sys_menu WHERE parent_id=page_menu
            AND NOT COALESCE((menu_type='F' AND perms='system:authAudit:export' AND remark='sfjz-auth-audit-owned'), FALSE))
        THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='日志菜单下存在非本次子项，拒绝回滚'; END IF;
        DELETE rm FROM sys_role_menu rm JOIN sys_menu m ON m.menu_id=rm.menu_id
          WHERE m.remark='sfjz-auth-audit-owned' AND (m.menu_id=page_menu OR (m.parent_id=page_menu AND m.menu_type='F' AND m.perms='system:authAudit:export'));
        DELETE FROM sys_menu WHERE parent_id=page_menu AND menu_type='F' AND perms='system:authAudit:export' AND remark='sfjz-auth-audit-owned';
        DELETE FROM sys_menu WHERE menu_id=page_menu AND remark='sfjz-auth-audit-owned';
    END IF;
    COMMIT;
    DO RELEASE_LOCK(CONCAT(DATABASE(), ':auth-audit-migration'));
END$$
DELIMITER ;
CALL sfjz_auth_audit_rollback();
DROP PROCEDURE sfjz_auth_audit_rollback;
-- 认证审计表故意保留。即使为空也不自动 DROP；物理撤销须单独确认，非空表须先备份。
