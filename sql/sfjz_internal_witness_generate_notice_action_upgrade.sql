-- 厂内见证计划“待发通知单”节点补齐建通知单系统动作。
-- 边界：只处理 form_key=5 的厂内见证计划流程，且第三个节点确认为 notice_ready/待发通知单、尚未包含 generateNotice。

UPDATE sys_workflow_config
SET config_json = CASE
        WHEN JSON_TYPE(JSON_EXTRACT(config_json, '$.nodes[2].actions')) = 'ARRAY'
        THEN JSON_ARRAY_APPEND(config_json, '$.nodes[2].actions', 'generateNotice')
        ELSE JSON_SET(config_json, '$.nodes[2].actions', JSON_ARRAY('generateNotice'))
    END,
    update_by = 'admin',
    update_time = SYSDATE(),
    remark = CONCAT(COALESCE(remark, ''), IF(COALESCE(remark, '') = '', '', '；'), '已补齐待发通知单节点建通知单动作')
WHERE form_key = 5
  AND del_flag = '0'
  AND JSON_VALID(config_json) = 1
  AND (
      JSON_UNQUOTE(JSON_EXTRACT(config_json, '$.nodes[2].name')) = '待发通知单'
      OR JSON_SEARCH(config_json, 'one', 'notice_ready', NULL, '$.nodes[2].sectionKeys[*]') IS NOT NULL
  )
  AND JSON_SEARCH(config_json, 'one', 'generateNotice', NULL, '$.nodes[2].actions[*]') IS NULL;

UPDATE sys_workflow_config_snapshot
SET config_snapshot = CASE
        WHEN JSON_TYPE(JSON_EXTRACT(config_snapshot, '$.nodes[2].actions')) = 'ARRAY'
        THEN JSON_ARRAY_APPEND(config_snapshot, '$.nodes[2].actions', 'generateNotice')
        ELSE JSON_SET(config_snapshot, '$.nodes[2].actions', JSON_ARRAY('generateNotice'))
    END,
    remark = CONCAT(COALESCE(remark, ''), IF(COALESCE(remark, '') = '', '', '；'), '已补齐待发通知单节点建通知单动作')
WHERE form_key = 5
  AND del_flag = '0'
  AND JSON_VALID(config_snapshot) = 1
  AND (
      JSON_UNQUOTE(JSON_EXTRACT(config_snapshot, '$.nodes[2].name')) = '待发通知单'
      OR JSON_SEARCH(config_snapshot, 'one', 'notice_ready', NULL, '$.nodes[2].sectionKeys[*]') IS NOT NULL
  )
  AND JSON_SEARCH(config_snapshot, 'one', 'generateNotice', NULL, '$.nodes[2].actions[*]') IS NULL;

UPDATE sys_workflow_instance
SET config_snapshot = CASE
        WHEN JSON_TYPE(JSON_EXTRACT(config_snapshot, '$.nodes[2].actions')) = 'ARRAY'
        THEN JSON_ARRAY_APPEND(config_snapshot, '$.nodes[2].actions', 'generateNotice')
        ELSE JSON_SET(config_snapshot, '$.nodes[2].actions', JSON_ARRAY('generateNotice'))
    END,
    update_by = 'admin',
    update_time = SYSDATE(),
    remark = CONCAT(COALESCE(remark, ''), IF(COALESCE(remark, '') = '', '', '；'), '已补齐待发通知单节点建通知单动作')
WHERE form_key = 5
  AND del_flag = '0'
  AND JSON_VALID(config_snapshot) = 1
  AND (
      JSON_UNQUOTE(JSON_EXTRACT(config_snapshot, '$.nodes[2].name')) = '待发通知单'
      OR JSON_SEARCH(config_snapshot, 'one', 'notice_ready', NULL, '$.nodes[2].sectionKeys[*]') IS NOT NULL
  )
  AND JSON_SEARCH(config_snapshot, 'one', 'generateNotice', NULL, '$.nodes[2].actions[*]') IS NULL;

