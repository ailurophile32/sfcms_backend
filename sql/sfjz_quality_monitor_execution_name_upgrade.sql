-- 质量监装放行节点展示名升级：回传 -> 监装执行。
-- 只按 WF_QMJZ / form_key=2 / MONITOR_RETURN / monitor_return 稳定编码更新结构化名称，
-- 不替换用户意见、沟通正文、处理摘要或其他流程数据。
-- 默认执行升级；需要回滚时，在同一会话中先执行：
-- SET @qmr_monitor_execution_rollback = 1;
-- 然后重新执行本文件，即可将结构化名称恢复为“回传”。

SET NAMES utf8mb4;
SET @qmr_monitor_execution_target_name := IF(
  COALESCE(@qmr_monitor_execution_rollback, 0) = 1,
  '回传',
  '监装执行'
);

-- 执行前核对范围，确认只命中质量监装放行流程。
SELECT @qmr_monitor_execution_target_name AS target_name;
SELECT COUNT(*) AS config_count
FROM sys_workflow_config
WHERE flow_code = 'WF_QMJZ' AND form_key = 2;
SELECT COUNT(*) AS snapshot_count
FROM sys_workflow_config_snapshot
WHERE flow_code = 'WF_QMJZ' AND form_key = 2;
SELECT COUNT(*) AS instance_count
FROM sys_workflow_instance
WHERE flow_code = 'WF_QMJZ' AND form_key = 2;

START TRANSACTION;

-- 当配置 JSON 确实存在目标 section/node 且名称不同时才写入，重复执行不会反复失效指纹。
UPDATE sys_workflow_config
SET config_json = JSON_SET(
      config_json,
      REPLACE(
        JSON_UNQUOTE(JSON_SEARCH(config_json, 'one', 'monitor_return', NULL, '$.sections[*].key')),
        '.key',
        '.name'
      ),
      @qmr_monitor_execution_target_name
    ),
    config_fingerprint = NULL,
    update_by = 'admin',
    update_time = NOW()
WHERE flow_code = 'WF_QMJZ'
  AND form_key = 2
  AND JSON_VALID(config_json) = 1
  AND JSON_SEARCH(config_json, 'one', 'monitor_return', NULL, '$.sections[*].key') IS NOT NULL
  AND NOT (
    JSON_UNQUOTE(JSON_EXTRACT(
      config_json,
      REPLACE(
        JSON_UNQUOTE(JSON_SEARCH(config_json, 'one', 'monitor_return', NULL, '$.sections[*].key')),
        '.key',
        '.name'
      )
    )) <=> @qmr_monitor_execution_target_name
  );

UPDATE sys_workflow_config
SET config_json = JSON_SET(
      config_json,
      REPLACE(
        JSON_UNQUOTE(JSON_SEARCH(config_json, 'one', 'MONITOR_RETURN', NULL, '$.nodes[*].nodeCode')),
        '.nodeCode',
        '.name'
      ),
      @qmr_monitor_execution_target_name
    ),
    config_fingerprint = NULL,
    update_by = 'admin',
    update_time = NOW()
WHERE flow_code = 'WF_QMJZ'
  AND form_key = 2
  AND JSON_VALID(config_json) = 1
  AND JSON_SEARCH(config_json, 'one', 'MONITOR_RETURN', NULL, '$.nodes[*].nodeCode') IS NOT NULL
  AND NOT (
    JSON_UNQUOTE(JSON_EXTRACT(
      config_json,
      REPLACE(
        JSON_UNQUOTE(JSON_SEARCH(config_json, 'one', 'MONITOR_RETURN', NULL, '$.nodes[*].nodeCode')),
        '.nodeCode',
        '.name'
      )
    )) <=> @qmr_monitor_execution_target_name
  );

UPDATE sys_workflow_config_snapshot
SET config_snapshot = JSON_SET(
      config_snapshot,
      REPLACE(
        JSON_UNQUOTE(JSON_SEARCH(config_snapshot, 'one', 'monitor_return', NULL, '$.sections[*].key')),
        '.key',
        '.name'
      ),
      @qmr_monitor_execution_target_name
    ),
    config_fingerprint = NULL
WHERE flow_code = 'WF_QMJZ'
  AND form_key = 2
  AND JSON_VALID(config_snapshot) = 1
  AND JSON_SEARCH(config_snapshot, 'one', 'monitor_return', NULL, '$.sections[*].key') IS NOT NULL
  AND NOT (
    JSON_UNQUOTE(JSON_EXTRACT(
      config_snapshot,
      REPLACE(
        JSON_UNQUOTE(JSON_SEARCH(config_snapshot, 'one', 'monitor_return', NULL, '$.sections[*].key')),
        '.key',
        '.name'
      )
    )) <=> @qmr_monitor_execution_target_name
  );

UPDATE sys_workflow_config_snapshot
SET config_snapshot = JSON_SET(
      config_snapshot,
      REPLACE(
        JSON_UNQUOTE(JSON_SEARCH(config_snapshot, 'one', 'MONITOR_RETURN', NULL, '$.nodes[*].nodeCode')),
        '.nodeCode',
        '.name'
      ),
      @qmr_monitor_execution_target_name
    ),
    config_fingerprint = NULL
WHERE flow_code = 'WF_QMJZ'
  AND form_key = 2
  AND JSON_VALID(config_snapshot) = 1
  AND JSON_SEARCH(config_snapshot, 'one', 'MONITOR_RETURN', NULL, '$.nodes[*].nodeCode') IS NOT NULL
  AND NOT (
    JSON_UNQUOTE(JSON_EXTRACT(
      config_snapshot,
      REPLACE(
        JSON_UNQUOTE(JSON_SEARCH(config_snapshot, 'one', 'MONITOR_RETURN', NULL, '$.nodes[*].nodeCode')),
        '.nodeCode',
        '.name'
      )
    )) <=> @qmr_monitor_execution_target_name
  );

UPDATE sys_workflow_instance
SET config_snapshot = JSON_SET(
      config_snapshot,
      REPLACE(
        JSON_UNQUOTE(JSON_SEARCH(config_snapshot, 'one', 'monitor_return', NULL, '$.sections[*].key')),
        '.key',
        '.name'
      ),
      @qmr_monitor_execution_target_name
    )
WHERE flow_code = 'WF_QMJZ'
  AND form_key = 2
  AND JSON_VALID(config_snapshot) = 1
  AND JSON_SEARCH(config_snapshot, 'one', 'monitor_return', NULL, '$.sections[*].key') IS NOT NULL
  AND NOT (
    JSON_UNQUOTE(JSON_EXTRACT(
      config_snapshot,
      REPLACE(
        JSON_UNQUOTE(JSON_SEARCH(config_snapshot, 'one', 'monitor_return', NULL, '$.sections[*].key')),
        '.key',
        '.name'
      )
    )) <=> @qmr_monitor_execution_target_name
  );

UPDATE sys_workflow_instance
SET config_snapshot = JSON_SET(
      config_snapshot,
      REPLACE(
        JSON_UNQUOTE(JSON_SEARCH(config_snapshot, 'one', 'MONITOR_RETURN', NULL, '$.nodes[*].nodeCode')),
        '.nodeCode',
        '.name'
      ),
      @qmr_monitor_execution_target_name
    )
WHERE flow_code = 'WF_QMJZ'
  AND form_key = 2
  AND JSON_VALID(config_snapshot) = 1
  AND JSON_SEARCH(config_snapshot, 'one', 'MONITOR_RETURN', NULL, '$.nodes[*].nodeCode') IS NOT NULL
  AND NOT (
    JSON_UNQUOTE(JSON_EXTRACT(
      config_snapshot,
      REPLACE(
        JSON_UNQUOTE(JSON_SEARCH(config_snapshot, 'one', 'MONITOR_RETURN', NULL, '$.nodes[*].nodeCode')),
        '.nodeCode',
        '.name'
      )
    )) <=> @qmr_monitor_execution_target_name
  );

UPDATE sys_workflow_instance
SET current_node_name = @qmr_monitor_execution_target_name
WHERE flow_code = 'WF_QMJZ'
  AND form_key = 2
  AND current_node_code = 'MONITOR_RETURN'
  AND NOT (current_node_name <=> @qmr_monitor_execution_target_name);

-- 回退上下文也是节点名称快照，按 from/to 稳定编码同步，不改动回退策略。
UPDATE sys_workflow_instance
SET rollback_context_json = CASE
      WHEN JSON_UNQUOTE(JSON_EXTRACT(rollback_context_json, '$.fromNodeCode')) = 'MONITOR_RETURN'
        AND JSON_UNQUOTE(JSON_EXTRACT(rollback_context_json, '$.toNodeCode')) = 'MONITOR_RETURN'
        THEN JSON_SET(
          rollback_context_json,
          '$.fromNodeName', @qmr_monitor_execution_target_name,
          '$.toNodeName', @qmr_monitor_execution_target_name
        )
      WHEN JSON_UNQUOTE(JSON_EXTRACT(rollback_context_json, '$.fromNodeCode')) = 'MONITOR_RETURN'
        THEN JSON_SET(rollback_context_json, '$.fromNodeName', @qmr_monitor_execution_target_name)
      ELSE JSON_SET(rollback_context_json, '$.toNodeName', @qmr_monitor_execution_target_name)
    END
WHERE flow_code = 'WF_QMJZ'
  AND form_key = 2
  AND JSON_VALID(rollback_context_json) = 1
  AND (
    JSON_UNQUOTE(JSON_EXTRACT(rollback_context_json, '$.fromNodeCode')) = 'MONITOR_RETURN'
    OR JSON_UNQUOTE(JSON_EXTRACT(rollback_context_json, '$.toNodeCode')) = 'MONITOR_RETURN'
  )
  AND (
    (
      JSON_UNQUOTE(JSON_EXTRACT(rollback_context_json, '$.fromNodeCode')) = 'MONITOR_RETURN'
      AND NOT (
        JSON_UNQUOTE(JSON_EXTRACT(rollback_context_json, '$.fromNodeName'))
          <=> @qmr_monitor_execution_target_name
      )
    )
    OR (
      JSON_UNQUOTE(JSON_EXTRACT(rollback_context_json, '$.toNodeCode')) = 'MONITOR_RETURN'
      AND NOT (
        JSON_UNQUOTE(JSON_EXTRACT(rollback_context_json, '$.toNodeName'))
          <=> @qmr_monitor_execution_target_name
      )
    )
  );

UPDATE sys_workflow_task t
JOIN sys_workflow_instance i ON i.instance_id = t.instance_id
SET t.node_name = @qmr_monitor_execution_target_name
WHERE i.flow_code = 'WF_QMJZ'
  AND i.form_key = 2
  AND t.node_code = 'MONITOR_RETURN'
  AND NOT (t.node_name <=> @qmr_monitor_execution_target_name);

UPDATE sys_workflow_task t
JOIN sys_workflow_instance i ON i.instance_id = t.instance_id
SET t.to_node_name = @qmr_monitor_execution_target_name
WHERE i.flow_code = 'WF_QMJZ'
  AND i.form_key = 2
  AND t.to_node_code = 'MONITOR_RETURN'
  AND NOT (t.to_node_name <=> @qmr_monitor_execution_target_name);

UPDATE sys_workflow_log
SET node_name = @qmr_monitor_execution_target_name
WHERE flow_code = 'WF_QMJZ'
  AND form_key = 2
  AND node_code = 'MONITOR_RETURN'
  AND NOT (node_name <=> @qmr_monitor_execution_target_name);

UPDATE sys_workflow_log
SET to_node_name = @qmr_monitor_execution_target_name
WHERE flow_code = 'WF_QMJZ'
  AND form_key = 2
  AND to_node_code = 'MONITOR_RETURN'
  AND NOT (to_node_name <=> @qmr_monitor_execution_target_name);

UPDATE sys_workflow_message m
JOIN sys_workflow_instance i ON i.instance_id = m.instance_id
SET m.node_name = @qmr_monitor_execution_target_name
WHERE i.flow_code = 'WF_QMJZ'
  AND i.form_key = 2
  AND m.node_code = 'MONITOR_RETURN'
  AND NOT (m.node_name <=> @qmr_monitor_execution_target_name);

COMMIT;

-- 执行后应全部为 0；非 0 表示存在未能按稳定编码同步的异常快照。
SELECT COUNT(*) AS stale_config_node_name_count
FROM sys_workflow_config
WHERE flow_code = 'WF_QMJZ'
  AND form_key = 2
  AND JSON_VALID(config_json) = 1
  AND JSON_SEARCH(config_json, 'one', 'MONITOR_RETURN', NULL, '$.nodes[*].nodeCode') IS NOT NULL
  AND NOT (
    JSON_UNQUOTE(JSON_EXTRACT(
      config_json,
      REPLACE(
        JSON_UNQUOTE(JSON_SEARCH(config_json, 'one', 'MONITOR_RETURN', NULL, '$.nodes[*].nodeCode')),
        '.nodeCode',
        '.name'
      )
    )) <=> @qmr_monitor_execution_target_name
  );
SELECT COUNT(*) AS stale_instance_current_name_count
FROM sys_workflow_instance
WHERE flow_code = 'WF_QMJZ'
  AND form_key = 2
  AND current_node_code = 'MONITOR_RETURN'
  AND NOT (current_node_name <=> @qmr_monitor_execution_target_name);
SELECT COUNT(*) AS stale_task_name_count
FROM sys_workflow_task t
JOIN sys_workflow_instance i ON i.instance_id = t.instance_id
WHERE i.flow_code = 'WF_QMJZ'
  AND i.form_key = 2
  AND (
    (t.node_code = 'MONITOR_RETURN' AND NOT (t.node_name <=> @qmr_monitor_execution_target_name))
    OR (t.to_node_code = 'MONITOR_RETURN' AND NOT (t.to_node_name <=> @qmr_monitor_execution_target_name))
  );
SELECT COUNT(*) AS stale_log_name_count
FROM sys_workflow_log
WHERE flow_code = 'WF_QMJZ'
  AND form_key = 2
  AND (
    (node_code = 'MONITOR_RETURN' AND NOT (node_name <=> @qmr_monitor_execution_target_name))
    OR (to_node_code = 'MONITOR_RETURN' AND NOT (to_node_name <=> @qmr_monitor_execution_target_name))
  );
SELECT COUNT(*) AS stale_message_name_count
FROM sys_workflow_message m
JOIN sys_workflow_instance i ON i.instance_id = m.instance_id
WHERE i.flow_code = 'WF_QMJZ'
  AND i.form_key = 2
  AND m.node_code = 'MONITOR_RETURN'
  AND NOT (m.node_name <=> @qmr_monitor_execution_target_name);
