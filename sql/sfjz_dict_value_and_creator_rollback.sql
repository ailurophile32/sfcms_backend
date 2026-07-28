-- 回滚仅删除本次新增列及其索引；已回填或新写入的业务数据不会自动还原为字典标签。
-- 特别说明：sf_witness_point_template.witness_point 已由标签转换为 value，回滚后仍保留 value。

ALTER TABLE `sf_work_area_staff`
  DROP COLUMN `create_user_id`;

ALTER TABLE `sf_witness_point_template`
  DROP COLUMN `create_user_id`;

ALTER TABLE `sf_component_plan_detail`
  DROP COLUMN `process_value`;
