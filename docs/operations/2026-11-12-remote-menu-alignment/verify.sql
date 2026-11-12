-- 只读核验：第一个查询预期0行；第二个查询查看最终一级菜单顺序与图标。
BEGIN READ ONLY;
WITH expected(menu_id,parent_id,order_num,icon,visible,status) AS (VALUES
  (1, 0, 23, 'ControlOutlined', '0', '0'),
  (142, 0, 3, 'BellOutlined', '0', '0'),
  (143, 0, 19, 'SettingOutlined', '0', '0'),
  (152, 0, 10, 'AppstoreOutlined', '0', '0'),
  (153, 0, 7, 'FileProtectOutlined', '0', '0'),
  (154, 0, 6, 'FileDoneOutlined', '0', '0'),
  (155, 0, 14, 'SafetyCertificateOutlined', '0', '0'),
  (156, 0, 16, 'SearchOutlined', '0', '0'),
  (157, 0, 13, 'NotificationOutlined', '0', '0'),
  (158, 0, 11, 'EyeOutlined', '0', '0'),
  (169, 0, 9, 'ScheduleOutlined', '0', '0'),
  (189, 0, 8, 'FileSyncOutlined', '0', '0'),
  (221, 0, 15, 'ContactsOutlined', '0', '0'),
  (264, 0, 18, 'FolderOpenOutlined', '1', '1'),
  (265, 0, 17, 'FileDoneOutlined', '0', '0'),
  (273, 0, 12, 'SolutionOutlined', '0', '0'),
  (288, 0, 18, 'FolderOpenOutlined', '0', '0'),
  (313, 0, 1, 'BarChartOutlined', '0', '0'),
  (319, 0, 2, 'CalendarOutlined', '0', '0')
)
SELECT e.menu_id,m.menu_name,to_jsonb(e) AS expected,
       jsonb_build_object('parent_id',m.parent_id,'order_num',m.order_num,'icon',m.icon,'visible',m.visible,'status',m.status) AS actual
FROM expected e LEFT JOIN public.sys_menu m USING(menu_id)
WHERE m.menu_id IS NULL OR (m.parent_id,m.order_num,m.icon,m.visible,m.status) IS DISTINCT FROM (e.parent_id,e.order_num,e.icon,e.visible,e.status);
SELECT menu_id,menu_name,parent_id,order_num,icon FROM public.sys_menu
WHERE del_flag='0' AND status='0' AND visible='0' AND menu_type IN ('M','C') AND parent_id=0 ORDER BY order_num,menu_id;
COMMIT;
