-- 只处理 2026-11-03 导入产生的重复工序 1100/525，保留先创建的 1036/464。
-- 8 月创建的见证点模板中存在数值 525，早于本字典项创建，不能据此改写模板业务匹配条件。
BEGIN;

DO $$
DECLARE
    changed_rows integer;
BEGIN
    PERFORM 1 FROM sf_dict_type
     WHERE dict_id = 3 AND dict_type = 'plan_process' AND del_flag = '0'
     FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'plan_process 字典类型与预检结果不一致';
    END IF;

    IF (SELECT count(*) FROM sf_dict_data
         WHERE dict_code IN (1036, 1100) AND dict_id = 3
           AND dict_label = '转子动平衡,超速,油漆'
           AND status = '0' AND del_flag = '0') <> 2
       OR NOT EXISTS (SELECT 1 FROM sf_dict_data
         WHERE dict_code = 1036 AND dict_value = '464'
           AND create_time = timestamp '2026-11-03 11:38:22')
       OR NOT EXISTS (SELECT 1 FROM sf_dict_data
         WHERE dict_code = 1100 AND dict_value = '525'
           AND create_time = timestamp '2026-11-03 11:38:33') THEN
        RAISE EXCEPTION '重复工序字典项与预检结果不一致';
    END IF;

    IF EXISTS (SELECT 1 FROM sf_component_plan_detail WHERE process_value = '525')
       OR EXISTS (SELECT 1 FROM sf_dispatch_plan_detail WHERE process_value = '525')
       OR EXISTS (SELECT 1 FROM sf_internal_witness_plan WHERE plan_process_value = '525')
       OR EXISTS (SELECT 1 FROM sf_rca_report WHERE process_dict_id = 1100)
       OR EXISTS (SELECT 1 FROM sf_witness_point_template
             WHERE plan_process_value = '525'
               AND (create_time IS NULL OR create_time >= timestamp '2026-11-03 11:38:33'
                    OR plan_process_name IS DISTINCT FROM '525')) THEN
        RAISE EXCEPTION '发现新业务引用或见证点模板变化，请重新核对后处理';
    END IF;

    UPDATE sf_dict_data
       SET status = '1', update_by = 'codex', update_time = current_timestamp
     WHERE dict_code = 1100 AND dict_id = 3 AND dict_value = '525'
       AND dict_label = '转子动平衡,超速,油漆'
       AND status = '0' AND del_flag = '0';
    GET DIAGNOSTICS changed_rows = ROW_COUNT;
    IF changed_rows <> 1 THEN
        RAISE EXCEPTION '预计停用 1 条重复工序，实际为 % 条', changed_rows;
    END IF;
END $$;

COMMIT;
