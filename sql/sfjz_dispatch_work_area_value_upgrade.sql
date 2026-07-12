-- 生产调度计划工区 label 转 value 增量升级
-- 适用：已执行 sfjz_soft_delete_work_area_upgrade.sql 的 MySQL 8 环境。
-- 说明：本脚本不新增 del_flag，只迁移 sf_dispatch_plan_detail.work_area。

DELIMITER $$

DROP PROCEDURE IF EXISTS `sp_sfjz_dispatch_work_area_value_check`$$
CREATE PROCEDURE `sp_sfjz_dispatch_work_area_value_check`()
BEGIN
    IF (SELECT COUNT(*) FROM `sf_dict_type` WHERE dict_type = 'work_area' AND status = '0') <> 1 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '升级中止：必须且只能存在一个启用的 work_area 字典类型';
    END IF;

    IF EXISTS (
        SELECT 1
        FROM `sf_dict_type` t
        JOIN `sf_dict_data` d ON d.dict_id = t.dict_id AND d.status = '0'
        WHERE t.dict_type = 'work_area' AND t.status = '0'
        GROUP BY d.dict_label
        HAVING COUNT(DISTINCT d.dict_value) > 1
    ) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '升级中止：启用的 work_area 字典存在同 label 对应多个 value';
    END IF;

    IF EXISTS (
        SELECT 1
        FROM `sf_dict_type` t
        JOIN `sf_dict_data` label_data ON label_data.dict_id = t.dict_id AND label_data.status = '0'
        JOIN `sf_dict_data` value_data ON value_data.dict_id = t.dict_id AND value_data.status = '0'
          AND label_data.dict_label = value_data.dict_value
          AND label_data.dict_value <> value_data.dict_value
        WHERE t.dict_type = 'work_area' AND t.status = '0'
    ) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '升级中止：启用的 work_area 字典存在 label/value 交叉歧义';
    END IF;

    IF EXISTS (
        SELECT 1
        FROM `sf_dispatch_plan_detail` p
        WHERE NULLIF(TRIM(p.work_area), '') IS NOT NULL
          AND NOT EXISTS (
              SELECT 1
              FROM `sf_dict_type` t
              JOIN `sf_dict_data` d ON d.dict_id = t.dict_id AND d.status = '0'
              WHERE t.dict_type = 'work_area' AND t.status = '0'
                AND (d.dict_label = p.work_area OR d.dict_value = p.work_area)
          )
    ) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '升级中止：生产调度明细存在无法匹配启用 work_area 字典的工区';
    END IF;
END$$

CALL `sp_sfjz_dispatch_work_area_value_check`()$$
DROP PROCEDURE `sp_sfjz_dispatch_work_area_value_check`$$

DELIMITER ;

UPDATE `sf_dispatch_plan_detail` p
JOIN `sf_dict_type` t
  ON t.dict_type = 'work_area' AND t.status = '0'
JOIN `sf_dict_data` d
  ON d.dict_id = t.dict_id AND d.status = '0' AND d.dict_label = p.work_area
SET p.work_area = d.dict_value,
    p.update_by = 'admin',
    p.update_time = SYSDATE()
WHERE p.work_area <> d.dict_value;

SELECT '升级完成' AS result,
       COUNT(*) AS remaining_label_rows
FROM `sf_dispatch_plan_detail` p
JOIN `sf_dict_type` t ON t.dict_type = 'work_area' AND t.status = '0'
JOIN `sf_dict_data` d ON d.dict_id = t.dict_id AND d.status = '0' AND d.dict_label = p.work_area
WHERE p.work_area <> d.dict_value;
