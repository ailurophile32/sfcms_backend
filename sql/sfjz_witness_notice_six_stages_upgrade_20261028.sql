-- PostgreSQL：见证通知五个办理阶段与独立完成阶段对齐，进度为0/20/40/60/80/100。
-- 执行前备份全部有效通知的notice_id、stage、progress、version、update_time、status、
-- workflow_instance_id及列默认值/注释；备份JSON须含migration、database、rows和回滚所需after_stage/after_progress。
-- 在执行连接中加载备份：SELECT set_config('sfjzcms.witness_notice_stage_backup', '<备份JSON>', false);
-- migration固定为witness_notice_six_stages_20261028；备份文件应保存于Git外的受限目录。
BEGIN;
SET LOCAL lock_timeout = '5s';
LOCK TABLE sf_witness_notice IN ACCESS EXCLUSIVE MODE;

DO $$
DECLARE
    backup jsonb := NULLIF(current_setting('sfjzcms.witness_notice_stage_backup', true), '')::jsonb;
BEGIN
    IF backup IS NULL
       OR backup->>'migration' IS DISTINCT FROM 'witness_notice_six_stages_20261028'
       OR backup->>'database' IS DISTINCT FROM current_database()
       OR jsonb_typeof(backup->'rows') IS DISTINCT FROM 'array'
       OR NOT (backup ? 'progress_default' AND backup ? 'stage_comment' AND backup ? 'progress_comment') THEN
        RAISE EXCEPTION '请先备份见证通知阶段字段与列元数据，并在当前连接加载匹配数据库的备份JSON';
    END IF;

    -- 备份必须覆盖本次全部有效行；同一备份允许重跑，但不能覆盖备份后的新办理事实。
    IF EXISTS (
        SELECT 1 FROM sf_witness_notice n
        LEFT JOIN jsonb_to_recordset(backup->'rows') AS b(
            notice_id bigint, stage smallint, progress smallint, after_stage smallint, after_progress smallint,
            version integer, update_time timestamp, status smallint, workflow_instance_id bigint)
            ON b.notice_id = n.notice_id
        WHERE n.del_flag = '0' AND (
            b.notice_id IS NULL OR n.version IS DISTINCT FROM b.version
            OR n.update_time IS DISTINCT FROM b.update_time OR n.status IS DISTINCT FROM b.status
            OR n.workflow_instance_id IS DISTINCT FROM b.workflow_instance_id
            OR ((n.stage, n.progress) IS DISTINCT FROM (b.stage, b.progress)
                AND (n.stage, n.progress) IS DISTINCT FROM (b.after_stage, b.after_progress)))
    ) THEN
        RAISE EXCEPTION '备份未覆盖当前通知或通知已发生业务修改，请重新备份后升级';
    END IF;
END $$;

-- 以本单据真实完成的实例为依据，不能单凭业务已关闭或progress=100推断完成。
UPDATE sf_witness_notice n
SET stage = 5, progress = 100
FROM sys_workflow_instance i
WHERE n.del_flag = '0'
  AND i.instance_id = n.workflow_instance_id AND i.del_flag = '0'
  AND i.form_key = 4 AND i.business_id = n.notice_id AND i.instance_status = 1
  AND (n.stage IS DISTINCT FROM 5 OR n.progress IS DISTINCT FROM 100);

-- 其它合法办理阶段只重算进度；未知编码、无实例的阶段5和已删除行保持原值。
UPDATE sf_witness_notice
SET progress = stage * 20
WHERE del_flag = '0' AND stage BETWEEN 0 AND 4
  AND progress IS DISTINCT FROM stage * 20;

ALTER TABLE sf_witness_notice ALTER COLUMN progress SET DEFAULT 0;
COMMENT ON COLUMN sf_witness_notice.stage IS
    '阶段（0见证通知信息录入 1客户出席人员安排 2内部出席人员安排 3见证执行信息录入 4审核关闭 5完成）';
COMMENT ON COLUMN sf_witness_notice.progress IS
    '阶段进度百分比（阶段0至5依次为0、20、40、60、80、100；仅真实完成为100）';
COMMIT;
