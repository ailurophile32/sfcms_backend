-- PostgreSQL跨环境恢复：连接原清理所在数据库，将下面批次号替换为清理脚本输出的cleanup_batch。
-- 只恢复该批次逻辑删除及原更新审计；后续人工改动、记录缺失或唯一键冲突都会整批拒绝。
SELECT current_database() AS target_database,inet_server_addr() AS server_address,current_user AS database_operator;
BEGIN;
SET LOCAL lock_timeout='5s';
SET LOCAL statement_timeout='60s';
LOCK TABLE public.sf_witness_point_template IN SHARE ROW EXCLUSIVE MODE;
LOCK TABLE public.sf_witness_template_orphan_process_backup IN SHARE ROW EXCLUSIVE MODE;
CREATE TEMP TABLE sf_wpt_restore_current_batch ON COMMIT DROP AS
SELECT '替换为清理脚本输出的批次号'::varchar AS batch;

DO $$
DECLARE batch_value varchar; expected_count bigint; restorable_count bigint; changed_count bigint;
BEGIN
    SELECT batch INTO batch_value FROM sf_wpt_restore_current_batch;
    IF batch_value !~ '^[0-9]{8}_[0-9]{6}_[a-f0-9]{12}$' OR NOT EXISTS(
        SELECT 1 FROM public.sf_witness_template_orphan_process_backup WHERE cleanup_batch=batch_value) THEN
        RAISE EXCEPTION '请填写本库已存在的清理批次号';
    END IF;
    SELECT count(*) INTO expected_count FROM public.sf_witness_template_orphan_process_backup
        WHERE cleanup_batch=batch_value AND restored_at IS NULL;
    SELECT count(*) INTO restorable_count FROM public.sf_witness_template_orphan_process_backup b
        JOIN public.sf_witness_point_template w ON w.template_id=b.template_id
        WHERE b.cleanup_batch=batch_value AND b.restored_at IS NULL
          AND w.del_flag=w.template_id::varchar AND w.update_by=b.audit_marker;
    IF expected_count<>restorable_count THEN
        RAISE EXCEPTION '本批存在记录缺失或清理后被修改，拒绝部分恢复';
    END IF;
    UPDATE public.sf_witness_point_template w
    SET del_flag=b.row_data->>'del_flag',
        update_user_id=(b.row_data->>'update_user_id')::bigint,
        update_by=b.row_data->>'update_by',update_time=(b.row_data->>'update_time')::timestamp
    FROM public.sf_witness_template_orphan_process_backup b
    WHERE b.cleanup_batch=batch_value AND b.restored_at IS NULL
      AND w.template_id=b.template_id AND w.del_flag=w.template_id::varchar AND w.update_by=b.audit_marker;
    GET DIAGNOSTICS changed_count=ROW_COUNT;
    IF changed_count<>expected_count THEN RAISE EXCEPTION '恢复数量与备份数量不一致，整批回滚'; END IF;
    UPDATE public.sf_witness_template_orphan_process_backup SET restored_at=clock_timestamp()
        WHERE cleanup_batch=batch_value AND restored_at IS NULL;
END $$;
COMMIT;
