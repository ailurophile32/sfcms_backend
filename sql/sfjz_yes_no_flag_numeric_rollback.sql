-- 回滚业务是/否字段为 Y/N。

ALTER TABLE sf_dispatch_plan_detail
  MODIFY is_supervised char(1) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT 'N' COMMENT '是否监造（Y是 N否）';

ALTER TABLE sf_witness_point_template
  MODIFY is_nuclear char(1) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT 'N' COMMENT '是否核电（Y是 N否）';

ALTER TABLE sf_supervision_agreement
  MODIFY has_ab_witness char(1) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT 'N' COMMENT '是否含A、B类见证点：Y是 N否';

ALTER TABLE sf_dict_data
  MODIFY is_default char(1) NOT NULL DEFAULT 'N' COMMENT '是否默认（Y是 N否）';

UPDATE sf_dispatch_plan_detail
SET is_supervised = CASE WHEN TRIM(CAST(is_supervised AS CHAR)) = '1' THEN 'Y' ELSE 'N' END;

UPDATE sf_witness_point_template
SET is_nuclear = CASE WHEN TRIM(CAST(is_nuclear AS CHAR)) = '1' THEN 'Y' ELSE 'N' END;

UPDATE sf_supervision_agreement
SET has_ab_witness = CASE WHEN TRIM(CAST(has_ab_witness AS CHAR)) = '1' THEN 'Y' ELSE 'N' END;

UPDATE sf_dict_data
SET is_default = CASE WHEN TRIM(CAST(is_default AS CHAR)) = '1' THEN 'Y' ELSE 'N' END;
