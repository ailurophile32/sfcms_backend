-- 仅在升级 SQL 实际更新了菜单 155 时执行回滚。
UPDATE sys_menu
SET menu_name = '质量监督放行'
WHERE menu_id = 155
  AND menu_name = '质量监装放行';
