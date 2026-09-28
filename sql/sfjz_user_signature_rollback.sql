-- 回滚前应先下线依赖个人电子签名字段的应用代码。
UPDATE sys_menu
SET menu_name = '见证通知打印', update_time = NOW()
WHERE perms = 'planManagement:witnessNotice:print';

ALTER TABLE sys_user DROP COLUMN signature_file_name;
