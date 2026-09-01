-- 计划台账软删除与部套件工区值存储回滚脚本
-- 安全约束：任一表已产生软删除数据时立即中止，不物理清除或恢复业务数据。

DELIMITER $$

DROP PROCEDURE IF EXISTS `sp_sfjz_plan_ledger_rollback_check`$$
CREATE PROCEDURE `sp_sfjz_plan_ledger_rollback_check`()
BEGIN
    IF EXISTS (SELECT 1 FROM `sf_component_plan` WHERE del_flag <> '0')
       OR EXISTS (SELECT 1 FROM `sf_component_plan_detail` WHERE del_flag <> '0')
       OR EXISTS (SELECT 1 FROM `sf_supervision_agreement` WHERE del_flag <> '0') THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '回滚中止：已存在软删除数据，请先明确恢复或清理策略';
    END IF;
END$$

CALL `sp_sfjz_plan_ledger_rollback_check`()$$
DROP PROCEDURE `sp_sfjz_plan_ledger_rollback_check`$$

DELIMITER ;

UPDATE `sf_component_plan_detail` detail
JOIN `sf_dict_type` dict_type
  ON dict_type.dict_type = 'work_area' AND dict_type.status = '0'
JOIN `sf_dict_data` dict_data
  ON dict_data.dict_id = dict_type.dict_id
 AND dict_data.dict_value = detail.work_area
 AND dict_data.status = '0'
SET detail.work_area = dict_data.dict_label,
    detail.update_time = SYSDATE()
WHERE detail.work_area <> dict_data.dict_label;

UPDATE `sf_dict_data` dict_data
JOIN `sf_dict_type` dict_type ON dict_type.dict_id = dict_data.dict_id
SET dict_data.dict_value = dict_data.dict_label,
    dict_data.update_by = 'admin',
    dict_data.update_time = SYSDATE()
WHERE dict_type.dict_type = 'work_area'
  AND dict_data.dict_label IN ('试装', '线圈')
  AND dict_data.status = '0'
  AND dict_data.dict_value <> dict_data.dict_label;

ALTER TABLE `sf_supervision_agreement`
  DROP INDEX `idx_sf_sa_del_flag`,
  DROP COLUMN `del_flag`;

ALTER TABLE `sf_component_plan_detail`
  DROP INDEX `idx_sf_cpd_plan_del`,
  DROP COLUMN `del_flag`;

ALTER TABLE `sf_component_plan`
  DROP INDEX `idx_sf_cp_del_flag`,
  DROP COLUMN `del_flag`;

SELECT '回滚完成' AS result;
