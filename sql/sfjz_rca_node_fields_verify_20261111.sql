-- 只读核验；在确认的目标库执行。升级首次及再次运行的备份条数和新版快照数应保持一致。
SELECT current_database(), current_schema();
SELECT c.config_id, c.status, c.version, n.item->>'name' AS node_name,
       a.item->>'submitButtonText' AS analysis_submit_text
FROM public.sys_workflow_config c
CROSS JOIN LATERAL jsonb_array_elements(c.config_json::jsonb->'nodes') n(item)
CROSS JOIN LATERAL jsonb_array_elements(c.config_json::jsonb->'nodes') a(item)
WHERE c.form_key = 3 AND c.del_flag = '0'
  AND n.item->>'nodeCode' = 'DUTY_MEASURE' AND a.item->>'nodeCode' = 'ANALYSIS';

SELECT s.snapshot_id, s.config_id, s.version, s.del_flag, n.item->>'name' AS node_name
FROM public.sys_workflow_config_snapshot s
JOIN public.rca_node_fields_20261111_backup b ON b.kind = 'snapshot' AND b.row_id = s.snapshot_id
CROSS JOIN LATERAL jsonb_array_elements(s.config_snapshot::jsonb->'nodes') n(item)
WHERE n.item->>'nodeCode' = 'DUTY_MEASURE' ORDER BY s.snapshot_id;

-- 旧实例仍按自己的冻结快照显示旧节点名；新实例按新版发布快照显示新名称。
SELECT i.instance_id, i.version, i.current_node_name, n.item->>'name' AS frozen_node_name
FROM public.sys_workflow_instance i
CROSS JOIN LATERAL jsonb_array_elements(i.config_snapshot::jsonb->'nodes') n(item)
WHERE i.form_key = 3 AND n.item->>'nodeCode' = 'DUTY_MEASURE' ORDER BY i.instance_id;

SELECT table_name, column_key, display_name, column_width, column_order
FROM public.sys_table_column_default WHERE table_name = 'overlay-rca-duty-measures';
SELECT kind, applied, count(*) FROM public.rca_node_fields_20261111_backup GROUP BY kind, applied;
-- 回滚后配置和标题应与 before_row 对应字段一致；新版快照 del_flag 应为其 snapshot_id，旧快照无写入。
