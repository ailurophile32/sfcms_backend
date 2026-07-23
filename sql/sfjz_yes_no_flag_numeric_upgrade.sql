-- 业务是/否字段统一为 0/1。
-- 执行前请先确认以下异常值查询为空；如不为空，先人工修正异常历史数据。

SELECT 'sf_dispatch_plan_detail.is_supervised' AS column_name, is_supervised AS bad_value, COUNT(*) AS row_count
FROM sf_dispatch_plan_detail
WHERE COALESCE(TRIM(CAST(is_supervised AS CHAR)), '') NOT IN ('', '0', '1', 'Y', 'N', 'y', 'n')
GROUP BY is_supervised;

SELECT 'sf_witness_point_template.is_nuclear' AS column_name, is_nuclear AS bad_value, COUNT(*) AS row_count
FROM sf_witness_point_template
WHERE COALESCE(TRIM(CAST(is_nuclear AS CHAR)), '') NOT IN ('', '0', '1', 'Y', 'N', 'y', 'n')
GROUP BY is_nuclear;

SELECT 'sf_supervision_agreement.has_ab_witness' AS column_name, has_ab_witness AS bad_value, COUNT(*) AS row_count
FROM sf_supervision_agreement
WHERE COALESCE(TRIM(CAST(has_ab_witness AS CHAR)), '') NOT IN ('', '0', '1', 'Y', 'N', 'y', 'n')
GROUP BY has_ab_witness;

SELECT 'sf_dict_data.is_default' AS column_name, is_default AS bad_value, COUNT(*) AS row_count
FROM sf_dict_data
WHERE COALESCE(TRIM(CAST(is_default AS CHAR)), '') NOT IN ('', '0', '1', 'Y', 'N', 'y', 'n')
GROUP BY is_default;

UPDATE sf_dispatch_plan_detail
SET is_supervised = CASE
  WHEN UPPER(TRIM(CAST(is_supervised AS CHAR))) IN ('Y', '1') THEN '1'
  ELSE '0'
END;

UPDATE sf_witness_point_template
SET is_nuclear = CASE
  WHEN UPPER(TRIM(CAST(is_nuclear AS CHAR))) IN ('Y', '1') THEN '1'
  ELSE '0'
END;

UPDATE sf_supervision_agreement
SET has_ab_witness = CASE
  WHEN UPPER(TRIM(CAST(has_ab_witness AS CHAR))) IN ('Y', '1') THEN '1'
  ELSE '0'
END;

UPDATE sf_dict_data
SET is_default = CASE
  WHEN UPPER(TRIM(CAST(is_default AS CHAR))) IN ('Y', '1') THEN '1'
  ELSE '0'
END;

ALTER TABLE sf_dispatch_plan_detail
  MODIFY is_supervised tinyint unsigned NOT NULL DEFAULT 0 COMMENT '是否监造（0否 1是）';

ALTER TABLE sf_witness_point_template
  MODIFY is_nuclear tinyint unsigned NOT NULL DEFAULT 0 COMMENT '是否核电（0否 1是）';

ALTER TABLE sf_supervision_agreement
  MODIFY has_ab_witness tinyint unsigned NOT NULL DEFAULT 0 COMMENT '是否含A、B类见证点（0否 1是）';

ALTER TABLE sf_dict_data
  MODIFY is_default tinyint unsigned NOT NULL DEFAULT 0 COMMENT '是否默认（0否 1是）';
