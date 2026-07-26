-- ----------------------------
-- 见证点模板批量初始化数据
-- 来源：添加见证点模版数据.xlsx / 生产调度计划明细
-- 规则：工序同时作为见证点；仅保留“是否监造=是”的唯一数据。
-- 默认：非核电、匹配修正天数 0、状态启用。
-- 约束：执行前必须存在且仅存在一个启用的 work_area、witness_point、plan_process 字典类型；
--       Excel 中的工区必须已在 work_area 字典中启用。
-- ----------------------------

SET NAMES utf8mb4;

SET @wpt_task_tag := 'wpt-template-import-20260724';
SET @wpt_operator := 'admin';

DROP TEMPORARY TABLE IF EXISTS `tmp_wpt_source_20260724`;
CREATE TEMPORARY TABLE `tmp_wpt_source_20260724` (
  `product_type` varchar(100) NOT NULL,
  `work_area_label` varchar(100) NOT NULL,
  `component_name` varchar(100) NOT NULL,
  `process_label` varchar(255) NOT NULL,
  PRIMARY KEY (`product_type`, `work_area_label`, `component_name`, `process_label`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

INSERT INTO `tmp_wpt_source_20260724`
  (`product_type`, `work_area_label`, `component_name`, `process_label`)
VALUES
  ('30万水冷', '外协', '定子', '机座加工（外协）'),
  ('30万水冷', '外协', '转子', '转子铣槽分包'),
  ('30万水冷', '电装', '定子', '定子压装'),
  ('30万水冷', '金工', '转子', '转子偏心孔'),
  ('30万水冷', '金工', '转子', '转子配镄'),
  ('30万水冷', '电装', '定子', '定子装屏蔽环等'),
  ('30万全氢冷', '电装', '定子', '铁心环机械手叠装'),
  ('30万水冷', '电装', '定子', '定子焊挡风环等'),
  ('30万水冷', '电装', '定子', '定子装筋'),
  ('30万水冷', '电装', '转子', '转子清理、喷漆'),
  ('30万水冷', '电装', '定子', '定子下层嵌线'),
  ('31万水冷', '金工', '转子', '转子护环退漆、进厂校调，拆风叶'),
  ('30万水冷', '电装', '定子', '定子下层烘焙'),
  ('32万水冷', '电装', '转子', '拆风扇座、汽励端大护环'),
  ('33万水冷', '电装', '转子', '敲出槽楔、拆端部垫块'),
  ('34万水冷', '电装', '转子', '拆除线圈、导电螺杆'),
  ('30万水冷', '电装', '转子', '转子嵌线(含敲槽楔、烘压)'),
  ('30万全氢冷', '电装', '定子', '定子铁心端部叠装'),
  ('35万水冷', '线圈', '转子', '线圈返修'),
  ('36万水冷', '电装', '转子', '转子清理、拆平衡螺丝'),
  ('44万水冷', '线圈', '转线', '转线焊接'),
  ('30万水冷', '电装', '定子', '定子上层嵌线'),
  ('37万水冷', '电装', '转子', '嵌线、试验'),
  ('30万全氢冷', '线圈', '定线', '定线落料、拼编换'),
  ('30万水冷', '线圈', '转线', '转线绕线'),
  ('30万水冷', '电装', '定子', '定子上层烘焙'),
  ('38万水冷', '电装', '转子', '烘压、冷却、试验'),
  ('30万全氢冷', '线圈', '定线', '定线直线胶化'),
  ('30万水冷', '电装', '定子', '定子敲槽锲 接头下嵌线台'),
  ('39万水冷', '电装', '转子', '配楔下垫条、敲槽楔、试验'),
  ('30万全氢冷', '线圈', '定线', '定线端部成型、胶化'),
  ('40万水冷', '电装', '转子', '配端部垫块、上车车止口，包护环绝缘、试验'),
  ('30万全氢冷', '电装', '定子', '定子主工位铁心环吊装、加压、及收紧支持筋'),
  ('41万水冷', '电装', '转子', '热套大护环、风扇及相关试验'),
  ('30万水冷', '金工', '转子', '转子车止口'),
  ('30万全氢冷', '线圈', '定线', '定线焊接'),
  ('30万水冷', '电装', '定子', '机座内环油漆'),
  ('42万水冷', '电装', '转子', '转子动平衡、超速'),
  ('30万水冷', '电装', '定子', '定子装管子、包绝缘(含散发)'),
  ('30万水冷', '金工', '转子', '转子钻铰'),
  ('30万水冷', '金工', '转子', '转子去毛'),
  ('43万水冷', '金工', '转子', '出厂校调、气密、通风试验、出厂试验、装箱发运'),
  ('30万水冷', '线圈', '转线', '转线退火'),
  ('30万水冷', '电装', '定子', '定子总烘、喷漆'),
  ('30万全氢冷', '线圈', '定线', '定线包扎'),
  ('30万水冷', '线圈', '转线', '转线包扎'),
  ('30万水冷', '电装', '定子', '定子清理 接小元件'),
  ('30万水冷', '金工', '定线', '转子配镄'),
  ('30万水冷', '试装', '定子', '定子电气试验'),
  ('30万水冷', '试装', '定子', '定子结尾'),
  ('30万全氢冷', '电装', '定子', '定子铁心翻身及清理'),
  ('30万全氢冷', '电装', '定子', '定子嵌线前准备、装锥环'),
  ('30万全氢冷', '电装', '定子', '定子下层嵌线、压杆绑扎、端部填塞、绑扎、下层耐压'),
  ('30万水冷', '电装', '转子', '转子整套(含烘焙)');

SET @wpt_work_area_dict_id := (
  SELECT MIN(`dict_id`)
  FROM `sf_dict_type`
  WHERE `dict_type` = 'work_area' AND `status` = '0'
  HAVING COUNT(*) = 1
);
SET @wpt_witness_point_dict_id := (
  SELECT MIN(`dict_id`)
  FROM `sf_dict_type`
  WHERE `dict_type` = 'witness_point' AND `status` = '0'
  HAVING COUNT(*) = 1
);
SET @wpt_plan_process_dict_id := (
  SELECT MIN(`dict_id`)
  FROM `sf_dict_type`
  WHERE `dict_type` = 'plan_process' AND `status` = '0'
  HAVING COUNT(*) = 1
);

-- 在写入正式表前校验三个字典类型及全部工区，失败时不会产生业务数据。
DROP TEMPORARY TABLE IF EXISTS `tmp_wpt_dict_type_check_20260724`;
CREATE TEMPORARY TABLE `tmp_wpt_dict_type_check_20260724` (
  `work_area_dict_id` bigint NOT NULL,
  `witness_point_dict_id` bigint NOT NULL,
  `plan_process_dict_id` bigint NOT NULL
) ENGINE = InnoDB;
INSERT INTO `tmp_wpt_dict_type_check_20260724`
VALUES (
  @wpt_work_area_dict_id,
  @wpt_witness_point_dict_id,
  @wpt_plan_process_dict_id
);

DROP TEMPORARY TABLE IF EXISTS `tmp_wpt_work_area_map_20260724`;
CREATE TEMPORARY TABLE `tmp_wpt_work_area_map_20260724` (
  `work_area_label` varchar(100) NOT NULL,
  `work_area_value` varchar(100) NOT NULL,
  PRIMARY KEY (`work_area_label`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
INSERT INTO `tmp_wpt_work_area_map_20260724` (`work_area_label`, `work_area_value`)
SELECT
  `source`.`work_area_label`,
  (
    SELECT `dict_data`.`dict_value`
    FROM `sf_dict_data` `dict_data`
    WHERE `dict_data`.`dict_id` = @wpt_work_area_dict_id
      AND `dict_data`.`status` = '0'
      AND (
        `dict_data`.`dict_label` = `source`.`work_area_label`
        OR `dict_data`.`dict_value` = `source`.`work_area_label`
      )
    ORDER BY (`dict_data`.`dict_label` = `source`.`work_area_label`) DESC
    LIMIT 1
  )
FROM (
  SELECT DISTINCT `work_area_label`
  FROM `tmp_wpt_source_20260724`
) `source`;

START TRANSACTION;

-- 补齐缺失的作业计划工序字典项，编号规则与导入服务保持一致。
SET @wpt_plan_process_max_value := (
  SELECT COALESCE(MAX(
    CASE
      WHEN `dict_value` REGEXP '^[0-9]+$' THEN CAST(`dict_value` AS UNSIGNED)
      ELSE 0
    END
  ), 0)
  FROM `sf_dict_data`
  WHERE `dict_id` = @wpt_plan_process_dict_id
);
SET @wpt_plan_process_max_sort := (
  SELECT COALESCE(MAX(`dict_sort`), 0)
  FROM `sf_dict_data`
  WHERE `dict_id` = @wpt_plan_process_dict_id
);

INSERT INTO `sf_dict_data`
  (`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `status`,
   `create_by`, `create_time`, `remark`)
SELECT
  @wpt_plan_process_dict_id,
  @wpt_plan_process_max_sort + `missing`.`row_no`,
  `missing`.`dict_label`,
  CAST(@wpt_plan_process_max_value + `missing`.`row_no` AS CHAR),
  '0',
  @wpt_operator,
  NOW(),
  @wpt_task_tag
FROM (
  SELECT
    `source`.`process_label` AS `dict_label`,
    ROW_NUMBER() OVER (ORDER BY `source`.`process_label`) AS `row_no`
  FROM (
    SELECT DISTINCT `process_label`
    FROM `tmp_wpt_source_20260724`
  ) `source`
  LEFT JOIN `sf_dict_data` `existing`
    ON `existing`.`dict_id` = @wpt_plan_process_dict_id
   AND `existing`.`dict_label` = `source`.`process_label`
  WHERE `existing`.`dict_code` IS NULL
) `missing`;
SET @wpt_inserted_plan_process_count := ROW_COUNT();

-- 最小方案：以同名工序补齐缺失的见证点字典项。
SET @wpt_witness_point_max_value := (
  SELECT COALESCE(MAX(
    CASE
      WHEN `dict_value` REGEXP '^[0-9]+$' THEN CAST(`dict_value` AS UNSIGNED)
      ELSE 0
    END
  ), 0)
  FROM `sf_dict_data`
  WHERE `dict_id` = @wpt_witness_point_dict_id
);
SET @wpt_witness_point_max_sort := (
  SELECT COALESCE(MAX(`dict_sort`), 0)
  FROM `sf_dict_data`
  WHERE `dict_id` = @wpt_witness_point_dict_id
);

INSERT INTO `sf_dict_data`
  (`dict_id`, `dict_sort`, `dict_label`, `dict_value`, `status`,
   `create_by`, `create_time`, `remark`)
SELECT
  @wpt_witness_point_dict_id,
  @wpt_witness_point_max_sort + `missing`.`row_no`,
  `missing`.`dict_label`,
  CAST(@wpt_witness_point_max_value + `missing`.`row_no` AS CHAR),
  '0',
  @wpt_operator,
  NOW(),
  @wpt_task_tag
FROM (
  SELECT
    `source`.`process_label` AS `dict_label`,
    ROW_NUMBER() OVER (ORDER BY `source`.`process_label`) AS `row_no`
  FROM (
    SELECT DISTINCT `process_label`
    FROM `tmp_wpt_source_20260724`
  ) `source`
  LEFT JOIN `sf_dict_data` `existing`
    ON `existing`.`dict_id` = @wpt_witness_point_dict_id
   AND `existing`.`dict_label` = `source`.`process_label`
  WHERE `existing`.`dict_code` IS NULL
) `missing`;
SET @wpt_inserted_witness_point_count := ROW_COUNT();

-- NOT NULL 约束用于阻止字典类型异常、工区缺失或字典项停用时产生不完整模板。
DROP TEMPORARY TABLE IF EXISTS `tmp_wpt_resolved_20260724`;
CREATE TEMPORARY TABLE `tmp_wpt_resolved_20260724` (
  `product_type` varchar(100) NOT NULL,
  `work_area` varchar(100) NOT NULL,
  `component_name` varchar(100) NOT NULL,
  `witness_point` varchar(255) NOT NULL,
  `plan_process` varchar(255) NOT NULL,
  PRIMARY KEY (`product_type`, `work_area`, `component_name`, `plan_process`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

INSERT INTO `tmp_wpt_resolved_20260724`
  (`product_type`, `work_area`, `component_name`, `witness_point`, `plan_process`)
SELECT
  `source`.`product_type`,
  `work_area`.`work_area_value`,
  `source`.`component_name`,
  (
    SELECT `dict_data`.`dict_value`
    FROM `sf_dict_data` `dict_data`
    WHERE `dict_data`.`dict_id` = @wpt_witness_point_dict_id
      AND `dict_data`.`status` = '0'
      AND (
        `dict_data`.`dict_label` = `source`.`process_label`
        OR `dict_data`.`dict_value` = `source`.`process_label`
      )
    ORDER BY (`dict_data`.`dict_label` = `source`.`process_label`) DESC
    LIMIT 1
  ),
  (
    SELECT `dict_data`.`dict_value`
    FROM `sf_dict_data` `dict_data`
    WHERE `dict_data`.`dict_id` = @wpt_plan_process_dict_id
      AND `dict_data`.`status` = '0'
      AND (
        `dict_data`.`dict_label` = `source`.`process_label`
        OR `dict_data`.`dict_value` = `source`.`process_label`
      )
    ORDER BY (`dict_data`.`dict_label` = `source`.`process_label`) DESC
    LIMIT 1
  )
FROM `tmp_wpt_source_20260724` `source`
INNER JOIN `tmp_wpt_work_area_map_20260724` `work_area`
  ON `work_area`.`work_area_label` = `source`.`work_area_label`;

INSERT INTO `sf_witness_point_template`
  (`product_type`, `is_nuclear`, `work_area`, `component_name`, `witness_point`,
   `plan_process`, `match_offset`, `status`, `create_by`, `create_time`, `remark`)
SELECT
  `source`.`product_type`,
  'N',
  `source`.`work_area`,
  `source`.`component_name`,
  `source`.`witness_point`,
  `source`.`plan_process`,
  0,
  '0',
  @wpt_operator,
  NOW(),
  @wpt_task_tag
FROM `tmp_wpt_resolved_20260724` `source`
WHERE NOT EXISTS (
  SELECT 1
  FROM `sf_witness_point_template` `existing`
  WHERE `existing`.`product_type` = `source`.`product_type`
    AND `existing`.`work_area` = `source`.`work_area`
    AND `existing`.`component_name` = `source`.`component_name`
    AND `existing`.`plan_process` = `source`.`plan_process`
);
SET @wpt_inserted_template_count := ROW_COUNT();

COMMIT;

SELECT
  (SELECT COUNT(*) FROM `tmp_wpt_source_20260724`) AS `source_count`,
  @wpt_inserted_plan_process_count AS `inserted_plan_process_count`,
  @wpt_inserted_witness_point_count AS `inserted_witness_point_count`,
  @wpt_inserted_template_count AS `inserted_template_count`;

DROP TEMPORARY TABLE IF EXISTS `tmp_wpt_resolved_20260724`;
DROP TEMPORARY TABLE IF EXISTS `tmp_wpt_work_area_map_20260724`;
DROP TEMPORARY TABLE IF EXISTS `tmp_wpt_dict_type_check_20260724`;
DROP TEMPORARY TABLE IF EXISTS `tmp_wpt_source_20260724`;

-- ----------------------------
-- 回滚 SQL（需要时单独执行）
-- 仅删除本脚本新增且未被其他模板引用的字典项。
-- ----------------------------
/*
SET @wpt_task_tag := 'wpt-template-import-20260724';

START TRANSACTION;

DELETE FROM `sf_witness_point_template`
WHERE `remark` = @wpt_task_tag;

DELETE `dict_data`
FROM `sf_dict_data` `dict_data`
INNER JOIN `sf_dict_type` `dict_type`
  ON `dict_type`.`dict_id` = `dict_data`.`dict_id`
WHERE `dict_data`.`remark` = @wpt_task_tag
  AND `dict_type`.`dict_type` = 'witness_point'
  AND NOT EXISTS (
    SELECT 1
    FROM `sf_witness_point_template` `template`
    WHERE `template`.`witness_point` = `dict_data`.`dict_value`
  );

DELETE `dict_data`
FROM `sf_dict_data` `dict_data`
INNER JOIN `sf_dict_type` `dict_type`
  ON `dict_type`.`dict_id` = `dict_data`.`dict_id`
WHERE `dict_data`.`remark` = @wpt_task_tag
  AND `dict_type`.`dict_type` = 'plan_process'
  AND NOT EXISTS (
    SELECT 1
    FROM `sf_witness_point_template` `template`
    WHERE `template`.`plan_process` = `dict_data`.`dict_value`
  );

COMMIT;
*/
