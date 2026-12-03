-- PostgreSQL跨环境只读核验。先连接需要处理的数据库；本套脚本仅针对public schema。
-- 工序类型或字典项停用不算缺失；已删除字典项不作为有效引用。
SELECT current_database() AS target_database,current_schema() AS current_schema,
       inet_server_addr() AS server_address,current_user AS database_operator;

SELECT t.dict_id,t.dict_name,t.status AS type_status,
       count(d.dict_code) FILTER(WHERE d.del_flag='0') AS undeleted_items
FROM public.sf_dict_type t LEFT JOIN public.sf_dict_data d ON d.dict_id=t.dict_id
WHERE t.dict_type='plan_process' AND t.del_flag='0'
GROUP BY t.dict_id,t.dict_name,t.status;

SELECT count(*) AS active_templates,
       count(*) FILTER(WHERE NOT EXISTS(
           SELECT 1 FROM public.sf_dict_data d JOIN public.sf_dict_type t ON t.dict_id=d.dict_id
           WHERE t.dict_type='plan_process' AND t.del_flag='0' AND d.del_flag='0'
             AND d.dict_value=w.plan_process_value)) AS orphan_process_templates
FROM public.sf_witness_point_template w WHERE w.del_flag='0';

-- 列出全部候选，不根据猜测的dict_code或名称反查改写value。
SELECT w.template_id,w.product_type,w.component_name,w.work_area_name,
       w.plan_process_value,w.plan_process_name,w.witness_point_name
FROM public.sf_witness_point_template w
WHERE w.del_flag='0' AND NOT EXISTS(
    SELECT 1 FROM public.sf_dict_data d JOIN public.sf_dict_type t ON t.dict_id=d.dict_id
    WHERE t.dict_type='plan_process' AND t.del_flag='0' AND d.del_flag='0'
      AND d.dict_value=w.plan_process_value)
ORDER BY w.template_id;
