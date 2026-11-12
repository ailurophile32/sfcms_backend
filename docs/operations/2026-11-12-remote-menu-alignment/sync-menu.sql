-- PostgreSQL；仅用于 47.120.64.188:15432/sfjzcms。
-- 单条UPDATE：同步19条菜单的层级、顺序、图标及隐藏/停用状态。
-- 已一致的行不会更新；本次仅生成此文件，未再次执行数据库修改。
UPDATE public.sys_menu AS m
SET parent_id   = v.parent_id,
    order_num   = v.order_num,
    icon        = v.icon,
    visible     = v.visible,
    status      = v.status,
    update_time = LOCALTIMESTAMP
FROM (VALUES
  (1, '系统管理', 0, 23, 'ControlOutlined', '0', '0'),
  (142, '通知待办', 0, 3, 'BellOutlined', '0', '0'),
  (143, '基础设置', 0, 19, 'SettingOutlined', '0', '0'),
  (152, '部套件计划', 0, 10, 'AppstoreOutlined', '0', '0'),
  (153, '核电质量计划', 0, 7, 'FileProtectOutlined', '0', '0'),
  (154, '监造协议台账', 0, 6, 'FileDoneOutlined', '0', '0'),
  (155, '质量监装放行', 0, 14, 'SafetyCertificateOutlined', '0', '0'),
  (156, '意见整改单', 0, 16, 'SearchOutlined', '0', '0'),
  (157, '见证通知管理', 0, 13, 'NotificationOutlined', '0', '0'),
  (158, '厂内见证计划', 0, 11, 'EyeOutlined', '0', '0'),
  (169, '生产调度计划', 0, 9, 'ScheduleOutlined', '0', '0'),
  (189, '中核质量计划变更单', 0, 8, 'FileSyncOutlined', '0', '0'),
  (221, '工作联系单', 0, 15, 'ContactsOutlined', '0', '0'),
  (264, '资料与知识管理', 0, 18, 'FolderOpenOutlined', '1', '1'),
  (265, '问题知识库', 0, 17, 'FileDoneOutlined', '0', '0'),
  (273, '供方见证计划', 0, 12, 'SolutionOutlined', '0', '0'),
  (288, '资料归档管理', 0, 18, 'FolderOpenOutlined', '0', '0'),
  (313, '统计分析', 0, 1, 'BarChartOutlined', '0', '0'),
  (319, '月报管理', 0, 2, 'CalendarOutlined', '0', '0')
) AS v(menu_id, menu_name, parent_id, order_num, icon, visible, status)
WHERE current_database() = 'sfjzcms'
  AND (
    SELECT CAST(control_info.system_identifier AS text)
    FROM pg_catalog.pg_control_system() AS control_info
  ) = '7703571848586916136'
  AND m.menu_id = v.menu_id
  AND m.menu_name = v.menu_name
  AND m.del_flag = '0'
  AND (m.parent_id, m.order_num, m.icon, m.visible, m.status)
      IS DISTINCT FROM
      (v.parent_id, v.order_num, v.icon, v.visible, v.status)
RETURNING m.menu_id, m.menu_name, m.parent_id, m.order_num,
          m.icon, m.visible, m.status;
