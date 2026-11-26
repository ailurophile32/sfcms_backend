-- 只读核验：先确认环境。执行配置合并脚本后重新打开编辑页检查五节点，再保存并发布。
SELECT current_database(),inet_server_addr(),inet_server_port(),current_user;
SELECT config_id,flow_name,form_key,status,version,config_fingerprint,
       jsonb_array_length(config_json::jsonb->'nodes') AS node_count
FROM public.sys_workflow_config WHERE form_key IN (4,8) AND del_flag='0' ORDER BY config_id;
SELECT c.config_id,c.flow_name,n.pos AS node_order,n.value->>'nodeCode' AS node_code,
       n.value->>'name' AS node_name,n.value->'sectionKeys' AS section_keys,
       n.value->>'stage' AS stage,n.value->>'signMode' AS sign_mode,
       n.value->>'operatorStrategy' AS operator_strategy,n.value->'operatorConfigs' AS operators,
       n.value->'actions' AS actions,n.value->'rollbackRule' AS rollback_rule
FROM public.sys_workflow_config c
CROSS JOIN LATERAL jsonb_array_elements(c.config_json::jsonb->'nodes') WITH ORDINALITY AS n(value,pos)
WHERE c.form_key IN (4,8) AND c.del_flag='0' ORDER BY c.config_id,n.pos;
-- 迁移指纹应在系统正式发布后被自动版本号+正式内容指纹替换；不要手工制造发布快照。
SELECT c.config_id,c.flow_name,c.version,c.config_fingerprint,
       s.snapshot_id,s.version AS published_version,
       jsonb_array_length(s.config_snapshot::jsonb->'nodes') AS published_node_count
FROM public.sys_workflow_config c
LEFT JOIN LATERAL (SELECT * FROM public.sys_workflow_config_snapshot
                   WHERE config_id=c.config_id AND del_flag='0' ORDER BY snapshot_id DESC LIMIT 1) s ON true
WHERE c.form_key IN (4,8) AND c.del_flag='0' ORDER BY c.config_id;
