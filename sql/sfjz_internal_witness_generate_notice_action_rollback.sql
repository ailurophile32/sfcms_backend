-- 厂内见证计划“待发通知单”节点建通知单系统动作回滚。
-- 回滚边界：只从 form_key=5 的第三个节点动作数组移除 generateNotice，不回退业务状态、流程实例或任务历史。

UPDATE sys_workflow_config
SET config_json = JSON_REMOVE(config_json,
        JSON_UNQUOTE(JSON_SEARCH(config_json, 'one', 'generateNotice', NULL, '$.nodes[2].actions[*]'))),
    update_by = 'admin',
    update_time = SYSDATE(),
    remark = CONCAT(COALESCE(remark, ''), IF(COALESCE(remark, '') = '', '', '；'), '已回滚待发通知单节点建通知单动作')
WHERE form_key = 5
  AND del_flag = '0'
  AND JSON_VALID(config_json) = 1
  AND (
      JSON_UNQUOTE(JSON_EXTRACT(config_json, '$.nodes[2].name')) = '待发通知单'
      OR JSON_SEARCH(config_json, 'one', 'notice_ready', NULL, '$.nodes[2].sectionKeys[*]') IS NOT NULL
  )
  AND JSON_SEARCH(config_json, 'one', 'generateNotice', NULL, '$.nodes[2].actions[*]') IS NOT NULL;

UPDATE sys_workflow_config_snapshot
SET config_snapshot = JSON_REMOVE(config_snapshot,
        JSON_UNQUOTE(JSON_SEARCH(config_snapshot, 'one', 'generateNotice', NULL, '$.nodes[2].actions[*]'))),
    remark = CONCAT(COALESCE(remark, ''), IF(COALESCE(remark, '') = '', '', '；'), '已回滚待发通知单节点建通知单动作')
WHERE form_key = 5
  AND del_flag = '0'
  AND JSON_VALID(config_snapshot) = 1
  AND (
      JSON_UNQUOTE(JSON_EXTRACT(config_snapshot, '$.nodes[2].name')) = '待发通知单'
      OR JSON_SEARCH(config_snapshot, 'one', 'notice_ready', NULL, '$.nodes[2].sectionKeys[*]') IS NOT NULL
  )
  AND JSON_SEARCH(config_snapshot, 'one', 'generateNotice', NULL, '$.nodes[2].actions[*]') IS NOT NULL;

UPDATE sys_workflow_instance
SET config_snapshot = JSON_REMOVE(config_snapshot,
        JSON_UNQUOTE(JSON_SEARCH(config_snapshot, 'one', 'generateNotice', NULL, '$.nodes[2].actions[*]'))),
    update_by = 'admin',
    update_time = SYSDATE(),
    remark = CONCAT(COALESCE(remark, ''), IF(COALESCE(remark, '') = '', '', '；'), '已回滚待发通知单节点建通知单动作')
WHERE form_key = 5
  AND del_flag = '0'
  AND JSON_VALID(config_snapshot) = 1
  AND (
      JSON_UNQUOTE(JSON_EXTRACT(config_snapshot, '$.nodes[2].name')) = '待发通知单'
      OR JSON_SEARCH(config_snapshot, 'one', 'notice_ready', NULL, '$.nodes[2].sectionKeys[*]') IS NOT NULL
  )
  AND JSON_SEARCH(config_snapshot, 'one', 'generateNotice', NULL, '$.nodes[2].actions[*]') IS NOT NULL;

