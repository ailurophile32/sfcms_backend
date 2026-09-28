-- 先执行本脚本，再发布个人签名及见证通知单 Word 导出代码。
ALTER TABLE sys_user
ADD COLUMN signature_file_name varchar(255) DEFAULT NULL
COMMENT '个人电子签名私有文件标识';

-- 保留原权限编码，避免角色授权失效；与列表 Excel 导出权限区分显示。
UPDATE sys_menu
SET menu_name = '见证通知单导出', update_time = NOW()
WHERE perms = 'planManagement:witnessNotice:print';
