-- 见证点模板改为六字段唯一口径。执行前确认当前表已使用 value/name 标准字段。
-- 先检查存量有效记录；如返回数据，须先处理重复记录，再执行 ALTER TABLE。
SELECT product_type, is_nuclear, work_area_value, component_name,
       witness_point_value, plan_process_value, COUNT(*) AS duplicate_count,
       GROUP_CONCAT(template_id ORDER BY template_id) AS template_ids
FROM sf_witness_point_template
WHERE del_flag = '0'
GROUP BY product_type, is_nuclear, work_area_value, component_name,
         witness_point_value, plan_process_value
HAVING COUNT(*) > 1;

ALTER TABLE sf_witness_point_template
    DROP INDEX uk_sf_wpt_match,
    ADD UNIQUE INDEX uk_sf_wpt_match
        (product_type, is_nuclear, work_area_value, component_name,
         witness_point_value, plan_process_value, del_flag);
