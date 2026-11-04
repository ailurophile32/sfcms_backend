-- 回滚会恢复编码 10 的 28 条业务记录和字典项 455；随后两个“线圈工区”启用项会再次并存。
BEGIN;
SET LOCAL lock_timeout = '5s';

DO $$
DECLARE
    changed_rows integer;
BEGIN
    PERFORM 1 FROM sf_dict_type
     WHERE dict_id = 1 AND dict_type = 'work_area' AND status = '0' AND del_flag = '0'
     FOR UPDATE;
    IF NOT FOUND OR NOT EXISTS (SELECT 1 FROM sf_dict_data
         WHERE dict_code = 455 AND dict_id = 1 AND dict_value = '10'
           AND dict_label = '线圈工区' AND status = '1' AND del_flag = '0'
           AND update_by = 'codex')
       OR NOT EXISTS (SELECT 1 FROM sf_dict_data
         WHERE dict_code = 567 AND dict_id = 1 AND dict_value = '17'
           AND dict_label = '线圈工区' AND status = '0' AND del_flag = '0') THEN
        RAISE EXCEPTION '线圈工区字典状态已变化，停止回滚';
    END IF;

    UPDATE sf_component_plan_detail SET work_area = '10'
     WHERE work_area = '17' AND detail_id IN
       (68,69,70,80,81,82,83,85,86,87,90,92,105,106,107,108,112,114,126,128,140,142,154,156);
    GET DIAGNOSTICS changed_rows = ROW_COUNT;
    IF changed_rows <> 24 THEN RAISE EXCEPTION '部套件明细预计恢复 24 条，实际 % 条', changed_rows; END IF;

    UPDATE sf_witness_notice SET work_area = '10'
     WHERE work_area = '17' AND notice_id IN (12,13);
    GET DIAGNOSTICS changed_rows = ROW_COUNT;
    IF changed_rows <> 2 THEN RAISE EXCEPTION '见证通知预计恢复 2 条，实际 % 条', changed_rows; END IF;

    UPDATE sf_kb_document SET work_area = '10'
     WHERE work_area = '17' AND document_id IN (160,165);
    GET DIAGNOSTICS changed_rows = ROW_COUNT;
    IF changed_rows <> 2 THEN RAISE EXCEPTION '知识库记录预计恢复 2 条，实际 % 条', changed_rows; END IF;

    UPDATE sf_dict_data
       SET status = '0', update_by = '超管', update_time = timestamp '2026-08-28 10:47:05'
     WHERE dict_code = 455 AND dict_id = 1 AND dict_value = '10'
       AND dict_label = '线圈工区' AND status = '1' AND del_flag = '0' AND update_by = 'codex';
    GET DIAGNOSTICS changed_rows = ROW_COUNT;
    IF changed_rows <> 1 THEN RAISE EXCEPTION '重复工区预计恢复 1 条，实际 % 条', changed_rows; END IF;
END $$;

COMMIT;
