-- 将“线圈工区”的历史编码 10 统一为 17，并停用重复字典项 455。
-- 仅修改预检时确认的 24 条部套件明细、2 条见证通知、2 条知识库记录；其他业务字段和审计时间保持原样。
BEGIN;
SET LOCAL lock_timeout = '5s';

DO $$
DECLARE
    changed_rows integer;
BEGIN
    PERFORM 1 FROM sf_dict_type
     WHERE dict_id = 1 AND dict_type = 'work_area' AND status = '0' AND del_flag = '0'
     FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'work_area 字典类型与预检结果不一致';
    END IF;

    IF (SELECT count(*) FROM sf_dict_data
         WHERE dict_code IN (455, 567) AND dict_id = 1 AND dict_label = '线圈工区'
           AND status = '0' AND del_flag = '0') <> 2
       OR NOT EXISTS (SELECT 1 FROM sf_dict_data
         WHERE dict_code = 455 AND dict_value = '10'
           AND create_time = timestamp '2026-08-28 10:43:53')
       OR NOT EXISTS (SELECT 1 FROM sf_dict_data
         WHERE dict_code = 567 AND dict_value = '17'
           AND create_time = timestamp '2026-09-22 09:38:53') THEN
        RAISE EXCEPTION '线圈工区字典项与预检结果不一致';
    END IF;

    IF (SELECT string_agg(detail_id::text, ',' ORDER BY detail_id)
          FROM sf_component_plan_detail WHERE work_area = '10')
          IS DISTINCT FROM '68,69,70,80,81,82,83,85,86,87,90,92,105,106,107,108,112,114,126,128,140,142,154,156'
       OR (SELECT string_agg(notice_id::text, ',' ORDER BY notice_id)
             FROM sf_witness_notice WHERE work_area = '10') IS DISTINCT FROM '12,13'
       OR (SELECT string_agg(document_id::text, ',' ORDER BY document_id)
             FROM sf_kb_document WHERE work_area = '10') IS DISTINCT FROM '160,165'
       OR EXISTS (SELECT 1 FROM sf_dispatch_plan_detail WHERE work_area = '10')
       OR EXISTS (SELECT 1 FROM sf_internal_witness_plan WHERE work_area_value = '10')
       OR EXISTS (SELECT 1 FROM sf_witness_point_template WHERE work_area_value = '10')
       OR EXISTS (SELECT 1 FROM sf_work_area_staff WHERE work_area = '10') THEN
        RAISE EXCEPTION '编码 10 的业务引用与预检结果不一致';
    END IF;

    UPDATE sf_component_plan_detail SET work_area = '17'
     WHERE work_area = '10' AND detail_id IN
       (68,69,70,80,81,82,83,85,86,87,90,92,105,106,107,108,112,114,126,128,140,142,154,156);
    GET DIAGNOSTICS changed_rows = ROW_COUNT;
    IF changed_rows <> 24 THEN RAISE EXCEPTION '部套件明细预计迁移 24 条，实际 % 条', changed_rows; END IF;

    UPDATE sf_witness_notice SET work_area = '17'
     WHERE work_area = '10' AND notice_id IN (12,13);
    GET DIAGNOSTICS changed_rows = ROW_COUNT;
    IF changed_rows <> 2 THEN RAISE EXCEPTION '见证通知预计迁移 2 条，实际 % 条', changed_rows; END IF;

    UPDATE sf_kb_document SET work_area = '17'
     WHERE work_area = '10' AND document_id IN (160,165);
    GET DIAGNOSTICS changed_rows = ROW_COUNT;
    IF changed_rows <> 2 THEN RAISE EXCEPTION '知识库记录预计迁移 2 条，实际 % 条', changed_rows; END IF;

    UPDATE sf_dict_data SET status = '1', update_by = 'codex', update_time = current_timestamp
     WHERE dict_code = 455 AND dict_id = 1 AND dict_value = '10'
       AND dict_label = '线圈工区' AND status = '0' AND del_flag = '0';
    GET DIAGNOSTICS changed_rows = ROW_COUNT;
    IF changed_rows <> 1 THEN RAISE EXCEPTION '重复工区预计停用 1 条，实际 % 条', changed_rows; END IF;
END $$;

COMMIT;
