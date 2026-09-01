-- 计划台账软删除与部套件工区值存储升级脚本
-- 适用：MySQL 8，执行前请完成数据库备份。

DELIMITER $$

DROP PROCEDURE IF EXISTS `sp_sfjz_plan_ledger_upgrade_check`$$
CREATE PROCEDURE `sp_sfjz_plan_ledger_upgrade_check`()
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM `sf_dict_type` t
        JOIN `sf_dict_data` d ON d.dict_id = t.dict_id
        WHERE t.dict_type = 'work_area' AND t.status = '0'
          AND d.dict_label = '试装' AND d.status = '0'
    ) OR NOT EXISTS (
        SELECT 1
        FROM `sf_dict_type` t
        JOIN `sf_dict_data` d ON d.dict_id = t.dict_id
        WHERE t.dict_type = 'work_area' AND t.status = '0'
          AND d.dict_label = '线圈' AND d.status = '0'
    ) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '升级中止：work_area 字典必须包含启用的试装、线圈字典项';
    END IF;

    IF EXISTS (
        SELECT 1
        FROM `sf_dict_type` t
        JOIN `sf_dict_data` d ON d.dict_id = t.dict_id
        WHERE t.dict_type = 'work_area'
          AND ((d.dict_value = '1' AND d.dict_label <> '试装')
            OR (d.dict_value = '2' AND d.dict_label <> '线圈'))
    ) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '升级中止：work_area 中 value=1/2 已被其他字典项占用';
    END IF;

    IF EXISTS (
        SELECT 1
        FROM (
            SELECT normalized.plan_id, normalized.job_no, normalized.component_name,
                   normalized.process_name, normalized.normalized_work_area
            FROM (
                SELECT detail.detail_id, detail.plan_id, detail.job_no, detail.component_name,
                       detail.process_name,
                       CASE detail.work_area
                           WHEN '试装' THEN '1'
                           WHEN '线圈' THEN '2'
                           ELSE COALESCE(MIN(dict_data.dict_value), detail.work_area)
                       END AS normalized_work_area
                FROM `sf_component_plan_detail` detail
                LEFT JOIN `sf_dict_type` dict_type
                  ON dict_type.dict_type = 'work_area' AND dict_type.status = '0'
                LEFT JOIN `sf_dict_data` dict_data
                  ON dict_data.dict_id = dict_type.dict_id
                 AND dict_data.dict_label = detail.work_area
                 AND dict_data.status = '0'
                GROUP BY detail.detail_id, detail.plan_id, detail.job_no, detail.component_name,
                         detail.process_name, detail.work_area
            ) normalized
            GROUP BY normalized.plan_id, normalized.job_no, normalized.component_name,
                     normalized.process_name, normalized.normalized_work_area
            HAVING COUNT(*) > 1
        ) conflict_rows
    ) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '升级中止：工区 label 转 value 后会产生部套件明细唯一键冲突，请先人工核对重复数据';
    END IF;
END$$

CALL `sp_sfjz_plan_ledger_upgrade_check`()$$
DROP PROCEDURE `sp_sfjz_plan_ledger_upgrade_check`$$

DELIMITER ;

ALTER TABLE `sf_component_plan`
  ADD COLUMN `del_flag` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '0' COMMENT '删除标记：0未删除，删除后写入本行自增主键值' AFTER `job_no_count`,
  ADD INDEX `idx_sf_cp_del_flag` (`del_flag`) USING BTREE;

ALTER TABLE `sf_component_plan_detail`
  ADD COLUMN `del_flag` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '0' COMMENT '删除标记：0未删除，删除后写入本行自增主键值' AFTER `work_area`,
  ADD INDEX `idx_sf_cpd_plan_del` (`plan_id`, `del_flag`) USING BTREE;

ALTER TABLE `sf_supervision_agreement`
  ADD COLUMN `del_flag` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '0' COMMENT '删除标记：0未删除，删除后写入本行自增主键值' AFTER `remind_status`,
  ADD INDEX `idx_sf_sa_del_flag` (`del_flag`) USING BTREE;

UPDATE `sf_dict_data` dict_data
JOIN `sf_dict_type` dict_type ON dict_type.dict_id = dict_data.dict_id
SET dict_data.dict_value = CASE dict_data.dict_label
        WHEN '试装' THEN '1'
        WHEN '线圈' THEN '2'
    END,
    dict_data.update_by = 'admin',
    dict_data.update_time = SYSDATE()
WHERE dict_type.dict_type = 'work_area'
  AND dict_data.dict_label IN ('试装', '线圈')
  AND dict_data.status = '0'
  AND dict_data.dict_value <> CASE dict_data.dict_label
        WHEN '试装' THEN '1'
        WHEN '线圈' THEN '2'
      END;

UPDATE `sf_component_plan_detail` detail
JOIN `sf_dict_type` dict_type
  ON dict_type.dict_type = 'work_area' AND dict_type.status = '0'
JOIN `sf_dict_data` dict_data
  ON dict_data.dict_id = dict_type.dict_id
 AND dict_data.dict_label = detail.work_area
 AND dict_data.status = '0'
SET detail.work_area = dict_data.dict_value,
    detail.update_time = SYSDATE()
WHERE detail.work_area <> dict_data.dict_value;

SELECT '升级完成' AS result,
       (SELECT COUNT(*) FROM `sf_component_plan` WHERE del_flag = '0') AS component_plan_count,
       (SELECT COUNT(*) FROM `sf_component_plan_detail` WHERE del_flag = '0') AS component_detail_count,
       (SELECT COUNT(*) FROM `sf_supervision_agreement` WHERE del_flag = '0') AS agreement_count;
