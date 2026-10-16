-- 统计看板常规/核电口径排查（只读，不修改任何数据，无需回滚脚本）。
-- 背景：厂内计划生成见证通知时曾固定写入“常规”(product_type=0)、“是否核电=否”(is_nuclear=0)；
--       核电质量计划来源(source_type=0)或签订情况为核电MQCP(plan_basis=4)的计划因此可能被统计为常规。
-- 新代码已按来源默认核电；本脚本列出存量疑似错标的有效通知，供业务确认。确认后再单独出修正与回滚脚本。

-- 1. 汇总：疑似错标数量（按来源原因拆分）
SELECT CASE WHEN p.source_type = 0 THEN '核电质量计划来源' ELSE '签订情况为核电MQCP' END AS reason,
       COUNT(*) AS notice_count
FROM sf_witness_notice n
JOIN sf_internal_witness_plan p ON p.plan_id = n.internal_plan_id AND p.del_flag = '0'
WHERE n.del_flag = '0'
  AND n.supplier_plan_id IS NULL
  AND n.product_type = 0
  AND (p.source_type = 0 OR p.plan_basis = 4)
GROUP BY CASE WHEN p.source_type = 0 THEN '核电质量计划来源' ELSE '签订情况为核电MQCP' END;

-- 2. 明细：逐条核对（通知编号、计划工号/项目/部件/见证点、来源与签订情况、通知当前状态）
SELECT n.notice_id, n.notice_no, n.status AS notice_status, n.product_type, n.is_nuclear,
       p.plan_id, p.job_no, p.project_name, p.component_name, p.witness_point_name,
       p.source_type, p.plan_basis, p.witness_result
FROM sf_witness_notice n
JOIN sf_internal_witness_plan p ON p.plan_id = n.internal_plan_id AND p.del_flag = '0'
WHERE n.del_flag = '0'
  AND n.supplier_plan_id IS NULL
  AND n.product_type = 0
  AND (p.source_type = 0 OR p.plan_basis = 4)
ORDER BY n.notice_id DESC;
