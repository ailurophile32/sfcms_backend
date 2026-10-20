-- 回滚前先检查新规则下已写入、但旧四字段口径冲突的有效记录。
-- 如返回数据，旧索引无法建立；须先按业务决定保留记录并处理冲突，不能直接删除。
SELECT product_type, work_area_value, component_name, plan_process_value,
       COUNT(*) AS duplicate_count,
       GROUP_CONCAT(template_id ORDER BY template_id) AS template_ids
FROM sf_witness_point_template
WHERE del_flag = '0'
GROUP BY product_type, work_area_value, component_name, plan_process_value
HAVING COUNT(*) > 1;

ALTER TABLE sf_witness_point_template
    DROP INDEX uk_sf_wpt_match,
    ADD UNIQUE INDEX uk_sf_wpt_match
        (product_type, work_area_value, component_name, plan_process_value, del_flag);
