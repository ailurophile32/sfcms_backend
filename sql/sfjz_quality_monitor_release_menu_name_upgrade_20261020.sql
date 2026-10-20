-- 将现有菜单 155 的历史错别字统一为“质量监装放行”。
UPDATE sys_menu
SET menu_name = '质量监装放行'
WHERE menu_id = 155
  AND menu_name = '质量监督放行';
