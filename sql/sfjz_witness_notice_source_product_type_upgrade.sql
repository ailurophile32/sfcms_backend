-- 见证通知保留来源实际产品类型快照，避免将通知自身的常规/核电分类用于知识库匹配。
ALTER TABLE sf_witness_notice
  ADD COLUMN source_product_type varchar(100) NULL COMMENT '来源计划实际产品类型快照' AFTER product_type;

-- 厂内计划已保存实际产品类型快照，只回填通知中尚未形成快照的记录。
UPDATE sf_witness_notice n
INNER JOIN sf_internal_witness_plan p
        ON p.plan_id = n.internal_plan_id
       AND p.del_flag = '0'
SET n.source_product_type = NULLIF(TRIM(p.product_type), '')
WHERE n.internal_plan_id IS NOT NULL
  AND NULLIF(TRIM(n.source_product_type), '') IS NULL
  AND NULLIF(TRIM(p.product_type), '') IS NOT NULL;

-- 供方计划没有产品类型字段；仅在工号和项目唯一命中有效监造协议时回填，歧义数据保留为空供人工核对。
UPDATE sf_witness_notice n
INNER JOIN sf_supplier_witness_plan p
        ON p.plan_id = n.supplier_plan_id
       AND p.del_flag = '0'
INNER JOIN (
    SELECT factory_job_no_capacity,
           project_name,
           MAX(NULLIF(TRIM(product_type), '')) AS product_type
    FROM sf_supervision_agreement
    WHERE del_flag = '0'
      AND NULLIF(TRIM(product_type), '') IS NOT NULL
    GROUP BY factory_job_no_capacity, project_name
    HAVING COUNT(*) = 1
) a
        ON a.factory_job_no_capacity = p.job_no
       AND a.project_name = p.project_name
SET n.source_product_type = a.product_type
WHERE n.supplier_plan_id IS NOT NULL
  AND NULLIF(TRIM(n.source_product_type), '') IS NULL;

-- 验证：结果不为零的记录表示来源缺失、来源已删除或供方协议无法唯一匹配，需要人工核对。
SELECT
  CASE WHEN internal_plan_id IS NOT NULL THEN 'internal'
       WHEN supplier_plan_id IS NOT NULL THEN 'supplier'
       ELSE 'unlinked' END AS source_type,
  COUNT(*) AS unresolved_count
FROM sf_witness_notice
WHERE del_flag = '0'
  AND NULLIF(TRIM(source_product_type), '') IS NULL
GROUP BY source_type;
