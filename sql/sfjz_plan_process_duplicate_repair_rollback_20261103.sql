-- 回滚后两个同名启用项会再次并存，仅在确需撤销数据修复时执行。
BEGIN;

DO $$
DECLARE
    changed_rows integer;
BEGIN
    PERFORM 1 FROM sf_dict_type
     WHERE dict_id = 3 AND dict_type = 'plan_process' AND del_flag = '0'
     FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'plan_process 字典类型与修复时不一致';
    END IF;

    UPDATE sf_dict_data
       SET status = '0', update_by = NULL,
           update_time = timestamp '2026-11-03 11:38:33'
     WHERE dict_code = 1100 AND dict_id = 3 AND dict_value = '525'
       AND dict_label = '转子动平衡,超速,油漆'
       AND status = '1' AND del_flag = '0' AND update_by = 'codex';
    GET DIAGNOSTICS changed_rows = ROW_COUNT;
    IF changed_rows <> 1 THEN
        RAISE EXCEPTION '预计恢复 1 条重复工序，实际为 % 条', changed_rows;
    END IF;
END $$;

COMMIT;
