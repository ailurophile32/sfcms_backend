-- PostgreSQL：精确恢复本次升级前的阶段、进度及列默认值/注释，不复活已删除通知。
-- 使用升级前保存的同一份备份JSON（包含升级后的after_stage/after_progress）：
-- SELECT set_config('sfjzcms.witness_notice_stage_backup', '<备份JSON>', false);
-- 回滚前停止旧/新版本写入；发现备份后新建或被业务修改的通知时整体拒绝，避免覆盖新办理事实。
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
        RAISE EXCEPTION '请先加载本数据库升级前的完整备份JSON';
    END IF;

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
        RAISE EXCEPTION '通知在备份后新增或发生业务修改，拒绝覆盖；请先核对变化再回滚';
    END IF;

    UPDATE sf_witness_notice n SET stage = b.stage, progress = b.progress
    FROM jsonb_to_recordset(backup->'rows') AS b(notice_id bigint, stage smallint, progress smallint)
    WHERE n.notice_id = b.notice_id AND n.del_flag = '0'
      AND (n.stage, n.progress) IS DISTINCT FROM (b.stage, b.progress);

    IF backup->>'progress_default' IS NULL THEN
        ALTER TABLE sf_witness_notice ALTER COLUMN progress DROP DEFAULT;
    ELSE
        EXECUTE format('ALTER TABLE sf_witness_notice ALTER COLUMN progress SET DEFAULT %s',
                backup->>'progress_default');
    END IF;
    EXECUTE format('COMMENT ON COLUMN sf_witness_notice.stage IS %L', backup->>'stage_comment');
    EXECUTE format('COMMENT ON COLUMN sf_witness_notice.progress IS %L', backup->>'progress_comment');
END $$;
COMMIT;
