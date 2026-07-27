-- 数据字典 value 存储与创建人用户ID扩展。
-- 执行前请备份 sf_component_plan_detail、sf_witness_point_template、sf_work_area_staff。

ALTER TABLE `sf_component_plan_detail`
  ADD COLUMN `process_value` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci
    NOT NULL DEFAULT '' COMMENT '工序业务字典值，匹配plan_process字典value' AFTER `process_name`,
  ADD INDEX `idx_sf_cpd_process_value` (`process_value`);

UPDATE `sf_component_plan_detail` detail
SET detail.`process_value` = COALESCE((
  SELECT dict.`dict_value`
  FROM `sys_dict_data` dict
  WHERE dict.`dict_type` = 'plan_process'
    AND dict.`status` = '0'
    AND (dict.`dict_value` = detail.`process_name` OR dict.`dict_label` = detail.`process_name`)
  ORDER BY (dict.`dict_value` = detail.`process_name`) DESC, dict.`dict_sort`, dict.`dict_code`
  LIMIT 1
), '');

ALTER TABLE `sf_witness_point_template`
  ADD COLUMN `create_user_id` bigint NULL DEFAULT NULL COMMENT '创建人用户ID' AFTER `status`,
  ADD INDEX `idx_sf_wpt_create_user_id` (`create_user_id`);

UPDATE `sf_witness_point_template` template
INNER JOIN `sys_user` user ON user.`user_name` = template.`create_by`
SET template.`create_user_id` = user.`user_id`
WHERE template.`create_by` IS NOT NULL
  AND template.`create_by` <> '';

UPDATE `sf_witness_point_template` template
SET template.`witness_point` = COALESCE((
  SELECT dict.`dict_value`
  FROM `sys_dict_data` dict
  WHERE dict.`dict_type` = 'witness_point'
    AND dict.`status` = '0'
    AND (dict.`dict_value` = template.`witness_point` OR dict.`dict_label` = template.`witness_point`)
  ORDER BY (dict.`dict_value` = template.`witness_point`) DESC, dict.`dict_sort`, dict.`dict_code`
  LIMIT 1
), template.`witness_point`);

ALTER TABLE `sf_work_area_staff`
  ADD COLUMN `create_user_id` bigint NULL DEFAULT NULL COMMENT '创建人用户ID' AFTER `status`,
  ADD INDEX `idx_sf_was_create_user_id` (`create_user_id`);

UPDATE `sf_work_area_staff` staff
INNER JOIN `sys_user` user ON user.`user_name` = staff.`create_by`
SET staff.`create_user_id` = user.`user_id`
WHERE staff.`create_by` IS NOT NULL
  AND staff.`create_by` <> '';
