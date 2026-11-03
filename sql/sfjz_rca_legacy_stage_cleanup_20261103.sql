-- PostgreSQL：在当前连接的数据库执行，不指定数据库，不依赖固定业务 ID。
-- 清理范围（任一条件命中）：
--   1. 旧阶段编码 stage=5 的 RCA，不再限定业务状态或流程状态。
--   2. 绑定的 RCA 实例冻结快照仍含“原因审核”节点，包括运行中的旧实例。
--      按 nodeCode=CAUSE_REVIEW、name=原因审核 或 sectionKeys 含 cause_review 识别。
-- 关联实例必须满足 form_key=3 且 business_id=report_id，避免波及其它业务流程。
-- 不依赖固定业务 ID；同时覆盖上次已删除 RCA 的关联遗留数据。
-- 采用逻辑删除：RCA、流程实例、任务、沟通接收通知、知识库归档的 del_flag 写入各自主键。
-- 运行中的目标实例改为已取消（4），目标待办改为已取消（3），避免继续办理或提醒。
-- sys_workflow_log、沟通正文、流程配置/发布快照和附件原件不修改，不增加兼容逻辑。
-- 可重复执行；输出本次目标 ID 和实际处理数量。无匹配目标时不写数据。
-- 如需恢复，必须核对本次输出的目标及关联行、原状态；勿批量重置删除标记或恢复已取消任务。

BEGIN;
SET LOCAL lock_timeout = '5s';
SET LOCAL statement_timeout = '30s';

DO $$
DECLARE
    target_report_ids bigint[];
    target_instance_ids bigint[];
    deleted_document_ids bigint[];
    deleted_task_count integer;
    deleted_recipient_count integer;
    deleted_instance_count integer;
    deleted_report_count integer;
BEGIN
    -- 保留已删除 RCA 作为清理来源，补齐上次脚本未处理的流程实例和待办。
    SELECT array_agg(target.report_id ORDER BY target.report_id),
           array_agg(DISTINCT target.instance_id ORDER BY target.instance_id)
               FILTER (WHERE target.instance_id IS NOT NULL)
      INTO target_report_ids, target_instance_ids
      FROM (
          SELECT r.report_id, i.instance_id
            FROM sf_rca_report r
            LEFT JOIN sys_workflow_instance i
              ON i.instance_id = r.workflow_instance_id
             AND i.form_key = 3 AND i.business_id = r.report_id
           WHERE r.stage = 5 OR EXISTS (
               SELECT 1
                 FROM jsonb_array_elements(coalesce(
                     nullif(btrim(i.config_snapshot::text), '')::jsonb -> 'nodes', '[]'::jsonb
                 )) node
                WHERE upper(node ->> 'nodeCode') = 'CAUSE_REVIEW'
                   OR node ->> 'name' = '原因审核'
                   OR coalesce(node -> 'sectionKeys', '[]'::jsonb) ? 'cause_review'
           )
           ORDER BY r.report_id
           FOR UPDATE OF r
      ) target;

    IF target_report_ids IS NULL THEN
        RAISE NOTICE '没有 stage=5 或快照含原因审核节点的旧 RCA，无需清理。';
        RETURN;
    END IF;

    -- 与业务办理保持先锁 RCA、再锁实例的顺序；只处理绑定到目标 RCA 的实例。
    PERFORM instance_id FROM sys_workflow_instance
     WHERE instance_id = ANY(target_instance_ids)
     ORDER BY instance_id FOR UPDATE;

    UPDATE sys_workflow_message_recipient
       SET del_flag = recipient_id::text
     WHERE instance_id = ANY(target_instance_ids) AND del_flag = '0';
    GET DIAGNOSTICS deleted_recipient_count = ROW_COUNT;

    UPDATE sys_workflow_task
       SET del_flag = task_id::text,
           task_status = CASE WHEN task_status = 0 THEN 3 ELSE task_status END,
           notify_status = 0,
           update_time = date_trunc('second', clock_timestamp())::timestamp
     WHERE instance_id = ANY(target_instance_ids) AND del_flag = '0';
    GET DIAGNOSTICS deleted_task_count = ROW_COUNT;

    UPDATE sys_workflow_instance
       SET del_flag = instance_id::text,
           instance_status = CASE WHEN instance_status = 0 THEN 4 ELSE instance_status END,
           current_assignee = NULL, current_assignee_name = NULL,
           update_time = date_trunc('second', clock_timestamp())::timestamp
     WHERE instance_id = ANY(target_instance_ids) AND del_flag = '0';
    GET DIAGNOSTICS deleted_instance_count = ROW_COUNT;

    -- 不伪造业务操作人账号；记录清理原因和时间，并保留已有身份字段。
    WITH deleted AS (
        UPDATE sf_kb_document
           SET del_flag = document_id::text,
               delete_reason = '按用户要求清理旧 RCA（stage=5 或冻结快照含原因审核），随关联 RCA 逻辑删除',
               deleted_time = date_trunc('second', clock_timestamp())::timestamp,
               update_time = date_trunc('second', clock_timestamp())::timestamp
         WHERE rca_report_id = ANY(target_report_ids) AND del_flag = '0'
         RETURNING document_id
    )
    SELECT array_agg(document_id ORDER BY document_id)
      INTO deleted_document_ids FROM deleted;

    UPDATE sf_rca_report
       SET del_flag = report_id::text,
           update_time = date_trunc('second', clock_timestamp())::timestamp
     WHERE report_id = ANY(target_report_ids) AND del_flag = '0';
    GET DIAGNOSTICS deleted_report_count = ROW_COUNT;

    RAISE NOTICE 'RCA 清理目标 report_id=%，绑定流程 instance_id=%。', target_report_ids, target_instance_ids;
    RAISE NOTICE '本次逻辑删除 RCA % 条；关联知识库归档 % 条，document_id=%。',
        deleted_report_count,
        coalesce(cardinality(deleted_document_ids), 0), deleted_document_ids;
    RAISE NOTICE '本次逻辑删除流程实例 % 条、流程任务 % 条、沟通接收通知 % 条；流程日志和沟通正文保留。',
        deleted_instance_count, deleted_task_count, deleted_recipient_count;
END $$;

COMMIT;

-- 应为 0；检查条件与清理范围保持一致，实例即便已逻辑删除也参与快照识别。
SELECT count(*) AS remaining_legacy_rca
  FROM sf_rca_report r
  LEFT JOIN sys_workflow_instance i
    ON i.instance_id = r.workflow_instance_id
   AND i.form_key = 3 AND i.business_id = r.report_id
 WHERE r.del_flag = '0' AND (
     r.stage = 5 OR EXISTS (
         SELECT 1
           FROM jsonb_array_elements(coalesce(
               nullif(btrim(i.config_snapshot::text), '')::jsonb -> 'nodes', '[]'::jsonb
           )) node
          WHERE upper(node ->> 'nodeCode') = 'CAUSE_REVIEW'
             OR node ->> 'name' = '原因审核'
             OR coalesce(node -> 'sectionKeys', '[]'::jsonb) ? 'cause_review'
     )
 );
