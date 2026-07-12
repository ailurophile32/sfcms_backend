-- ----------------------------
-- 部套件计划验收测试数据
-- 目的：覆盖部套件计划列表查询、月度详情、工序明细检索、导出 Excel、清空后导入等验收要点
-- 依赖：sfjz_component_plan.sql 已执行，且 work_area 字典已存在（试装/线圈/电装/金工/临港试装/临港定子/外协 等）
-- 工区取值说明：测试数据用 label 编排，通过 work_area 字典转换后落库 dict_value
-- 幂等：计划按 plan_month 唯一 UPSERT，明细按唯一键 ON DUPLICATE KEY UPDATE；重复执行可刷新统计
-- ----------------------------

-- 1) 月度计划（4 个月，覆盖已归档/上月/当前月场景，备注与来源文件提供关键字检索维度）
INSERT INTO `sf_component_plan`
    (plan_month, source_file_name, detail_count, job_no_count, create_by, create_time, update_by, update_time, remark)
VALUES
    ('2026-04', '2026年4月部套件计划.xlsx', 10, 5, 'admin', NOW(), 'admin', NOW(), '4月计划-定子与转子主线，已完成归档'),
    ('2026-05', '2026年5月部套件计划.xlsx',  8, 4, 'admin', NOW(), 'admin', NOW(), '5月计划-临港试装新增部套件'),
    ('2026-06', '2026年6月部套件计划.xlsx', 12, 6, 'admin', NOW(), 'admin', NOW(), '6月计划-核电项目部套件，重点关注'),
    ('2026-07', '2026年7月部套件计划.xlsx', 11, 5, 'admin', NOW(), 'admin', NOW(), '7月计划-电装与金工主线')
ON DUPLICATE KEY UPDATE
    source_file_name = VALUES(source_file_name),
    detail_count     = VALUES(detail_count),
    job_no_count     = VALUES(job_no_count),
    update_by        = VALUES(update_by),
    update_time      = VALUES(update_time),
    remark           = VALUES(remark),
    del_flag         = '0';

-- 2) 工序明细：2026-04（5 工号 / 10 明细，覆盖试装/金工/电装/线圈）
INSERT INTO `sf_component_plan_detail`
    (plan_id, job_no, component_name, process_name, start_date, finish_date, work_area, create_by, create_time, update_by, update_time, remark)
SELECT p.plan_id, v.job_no, v.component_name, v.process_name, v.start_date, v.finish_date, work_area_data.dict_value, 'admin', NOW(), 'admin', NOW(), v.remark
FROM `sf_component_plan` p
JOIN (
    SELECT '2026-04' AS plan_month, 'A001-001' AS job_no, '定子机座' AS component_name, '焊接'         AS process_name, DATE'2026-04-01' AS start_date, DATE'2026-04-10' AS finish_date, '试装' AS work_area, '4月-机座焊接'     AS remark
    UNION ALL SELECT '2026-04','A001-001','定子机座','装配',         DATE'2026-04-11', DATE'2026-04-20', '试装','4月-机座装配'
    UNION ALL SELECT '2026-04','A001-002','转子轴',  '精车',         DATE'2026-04-02', DATE'2026-04-12', '金工','4月-转子精车'
    UNION ALL SELECT '2026-04','A001-002','转子轴',  '超速',         DATE'2026-04-13', DATE'2026-04-22', '金工','4月-转子超速'
    UNION ALL SELECT '2026-04','B002-001','端盖',    '装配',         DATE'2026-04-03', DATE'2026-04-10', '电装','4月-端盖装配'
    UNION ALL SELECT '2026-04','B002-001','端盖',    '试装',         DATE'2026-04-11', DATE'2026-04-18', '试装','4月-端盖试装'
    UNION ALL SELECT '2026-04','B002-002','铁芯',    '压装',         DATE'2026-04-05', DATE'2026-04-15', '金工','4月-铁芯压装'
    UNION ALL SELECT '2026-04','B002-002','铁芯',    '清理电气试验', DATE'2026-04-16', DATE'2026-04-25', '电装','4月-铁芯电气试验'
    UNION ALL SELECT '2026-04','C003-001','定子线圈','嵌线',         DATE'2026-04-06', DATE'2026-04-16', '线圈','4月-定子嵌线'
    UNION ALL SELECT '2026-04','C003-001','定子线圈','定线VPI',      DATE'2026-04-17', DATE'2026-04-26', '线圈','4月-定子VPI'
) v ON v.plan_month = p.plan_month
JOIN `sf_dict_type` work_area_type ON work_area_type.dict_type = 'work_area' AND work_area_type.status = '0'
JOIN `sf_dict_data` work_area_data ON work_area_data.dict_id = work_area_type.dict_id AND work_area_data.dict_label = v.work_area AND work_area_data.status = '0'
ON DUPLICATE KEY UPDATE
    start_date  = VALUES(start_date),
    finish_date = VALUES(finish_date),
    work_area   = VALUES(work_area),
    remark      = VALUES(remark),
    del_flag    = '0';

-- 3) 工序明细：2026-05（4 工号 / 8 明细，含临港试装、临港定子）
INSERT INTO `sf_component_plan_detail`
    (plan_id, job_no, component_name, process_name, start_date, finish_date, work_area, create_by, create_time, update_by, update_time, remark)
SELECT p.plan_id, v.job_no, v.component_name, v.process_name, v.start_date, v.finish_date, work_area_data.dict_value, 'admin', NOW(), 'admin', NOW(), v.remark
FROM `sf_component_plan` p
JOIN (
    SELECT '2026-05' AS plan_month, 'A001-003' AS job_no, '定子机座' AS component_name, '焊接'    AS process_name, DATE'2026-05-02' AS start_date, DATE'2026-05-10' AS finish_date, '临港定子' AS work_area, '5月-临港机座焊接' AS remark
    UNION ALL SELECT '2026-05','A001-003','定子机座','装配',   DATE'2026-05-11', DATE'2026-05-18', '临港试装','5月-临港机座装配'
    UNION ALL SELECT '2026-05','A001-004','转子轴',  '精车',   DATE'2026-05-03', DATE'2026-05-12', '金工',    '5月-转子精车'
    UNION ALL SELECT '2026-05','A001-004','转子轴',  '超速',   DATE'2026-05-13', DATE'2026-05-22', '金工',    '5月-转子超速'
    UNION ALL SELECT '2026-05','B002-003','端盖',    '装配',   DATE'2026-05-04', DATE'2026-05-10', '电装',    '5月-端盖装配'
    UNION ALL SELECT '2026-05','B002-003','端盖',    '试装',   DATE'2026-05-11', DATE'2026-05-18', '临港试装','5月-端盖试装'
    UNION ALL SELECT '2026-05','C003-002','定子线圈','嵌线',   DATE'2026-05-05', DATE'2026-05-15', '线圈',    '5月-定子嵌线'
    UNION ALL SELECT '2026-05','C003-002','定子线圈','定线VPI',DATE'2026-05-16', DATE'2026-05-25', '线圈',    '5月-定子VPI'
) v ON v.plan_month = p.plan_month
JOIN `sf_dict_type` work_area_type ON work_area_type.dict_type = 'work_area' AND work_area_type.status = '0'
JOIN `sf_dict_data` work_area_data ON work_area_data.dict_id = work_area_type.dict_id AND work_area_data.dict_label = v.work_area AND work_area_data.status = '0'
ON DUPLICATE KEY UPDATE
    start_date  = VALUES(start_date),
    finish_date = VALUES(finish_date),
    work_area   = VALUES(work_area),
    remark      = VALUES(remark),
    del_flag    = '0';

-- 4) 工序明细：2026-06（6 工号 / 12 明细，核电项目，覆盖试装/金工/电装/线圈）
INSERT INTO `sf_component_plan_detail`
    (plan_id, job_no, component_name, process_name, start_date, finish_date, work_area, create_by, create_time, update_by, update_time, remark)
SELECT p.plan_id, v.job_no, v.component_name, v.process_name, v.start_date, v.finish_date, work_area_data.dict_value, 'admin', NOW(), 'admin', NOW(), v.remark
FROM `sf_component_plan` p
JOIN (
    SELECT '2026-06' AS plan_month, 'N001-001' AS job_no, '定子机座' AS component_name, '焊接'                AS process_name, DATE'2026-06-01' AS start_date, DATE'2026-06-08' AS finish_date, '试装' AS work_area, '6月-核电机座焊接'     AS remark
    UNION ALL SELECT '2026-06','N001-001','定子机座','装配',                DATE'2026-06-09', DATE'2026-06-16', '试装','6月-核电机座装配'
    UNION ALL SELECT '2026-06','N001-001','定子机座','清理电气试验',        DATE'2026-06-17', DATE'2026-06-25', '电装','6月-核电机座电气试验'
    UNION ALL SELECT '2026-06','N001-002','转子轴',  '精车',                DATE'2026-06-02', DATE'2026-06-10', '金工','6月-核电转子精车'
    UNION ALL SELECT '2026-06','N001-002','转子轴',  '超速',                DATE'2026-06-11', DATE'2026-06-20', '金工','6月-核电转子超速'
    UNION ALL SELECT '2026-06','N002-001','端盖',    '装配',                DATE'2026-06-03', DATE'2026-06-09', '电装','6月-核电端盖装配'
    UNION ALL SELECT '2026-06','N002-001','端盖',    '试装',                DATE'2026-06-10', DATE'2026-06-16', '试装','6月-核电端盖试装'
    UNION ALL SELECT '2026-06','N002-002','铁芯',    '压装',                DATE'2026-06-04', DATE'2026-06-14', '金工','6月-核电铁芯压装'
    UNION ALL SELECT '2026-06','N003-001','定子线圈','嵌线',                DATE'2026-06-05', DATE'2026-06-12', '线圈','6月-核电定子嵌线'
    UNION ALL SELECT '2026-06','N003-001','定子线圈','定线VPI',             DATE'2026-06-13', DATE'2026-06-22', '线圈','6月-核电定子VPI'
    UNION ALL SELECT '2026-06','N003-001','定子线圈','定线端部成型、胶化',  DATE'2026-06-23', DATE'2026-06-30', '线圈','6月-核电定子胶化'
    UNION ALL SELECT '2026-06','N003-002','转子线圈','嵌线',                DATE'2026-06-06', DATE'2026-06-15', '线圈','6月-核电转子嵌线'
) v ON v.plan_month = p.plan_month
JOIN `sf_dict_type` work_area_type ON work_area_type.dict_type = 'work_area' AND work_area_type.status = '0'
JOIN `sf_dict_data` work_area_data ON work_area_data.dict_id = work_area_type.dict_id AND work_area_data.dict_label = v.work_area AND work_area_data.status = '0'
ON DUPLICATE KEY UPDATE
    start_date  = VALUES(start_date),
    finish_date = VALUES(finish_date),
    work_area   = VALUES(work_area),
    remark      = VALUES(remark),
    del_flag    = '0';

-- 5) 工序明细：2026-07（5 工号 / 11 明细，当前月，电装与金工主线）
INSERT INTO `sf_component_plan_detail`
    (plan_id, job_no, component_name, process_name, start_date, finish_date, work_area, create_by, create_time, update_by, update_time, remark)
SELECT p.plan_id, v.job_no, v.component_name, v.process_name, v.start_date, v.finish_date, work_area_data.dict_value, 'admin', NOW(), 'admin', NOW(), v.remark
FROM `sf_component_plan` p
JOIN (
    SELECT '2026-07' AS plan_month, 'A001-005' AS job_no, '定子机座' AS component_name, '焊接'         AS process_name, DATE'2026-07-01' AS start_date, DATE'2026-07-08' AS finish_date, '试装' AS work_area, '7月-机座焊接'     AS remark
    UNION ALL SELECT '2026-07','A001-005','定子机座','装配',         DATE'2026-07-09', DATE'2026-07-16', '试装','7月-机座装配'
    UNION ALL SELECT '2026-07','A001-006','转子轴',  '精车',         DATE'2026-07-02', DATE'2026-07-09', '金工','7月-转子精车'
    UNION ALL SELECT '2026-07','A001-006','转子轴',  '超速',         DATE'2026-07-10', DATE'2026-07-17', '金工','7月-转子超速'
    UNION ALL SELECT '2026-07','A001-006','转子轴',  '转子出厂校调', DATE'2026-07-18', DATE'2026-07-25', '金工','7月-转子校调'
    UNION ALL SELECT '2026-07','B002-004','端盖',    '装配',         DATE'2026-07-03', DATE'2026-07-09', '电装','7月-端盖装配'
    UNION ALL SELECT '2026-07','B002-004','端盖',    '试装',         DATE'2026-07-10', DATE'2026-07-15', '试装','7月-端盖试装'
    UNION ALL SELECT '2026-07','B002-005','冷却器',  '装配',         DATE'2026-07-04', DATE'2026-07-10', '电装','7月-冷却器装配'
    UNION ALL SELECT '2026-07','B002-005','冷却器',  '试装',         DATE'2026-07-11', DATE'2026-07-18', '试装','7月-冷却器试装'
    UNION ALL SELECT '2026-07','C003-003','定子线圈','嵌线',         DATE'2026-07-05', DATE'2026-07-14', '线圈','7月-定子嵌线'
    UNION ALL SELECT '2026-07','C003-003','定子线圈','定线VPI',      DATE'2026-07-15', DATE'2026-07-24', '线圈','7月-定子VPI'
) v ON v.plan_month = p.plan_month
JOIN `sf_dict_type` work_area_type ON work_area_type.dict_type = 'work_area' AND work_area_type.status = '0'
JOIN `sf_dict_data` work_area_data ON work_area_data.dict_id = work_area_type.dict_id AND work_area_data.dict_label = v.work_area AND work_area_data.status = '0'
ON DUPLICATE KEY UPDATE
    start_date  = VALUES(start_date),
    finish_date = VALUES(finish_date),
    work_area   = VALUES(work_area),
    remark      = VALUES(remark),
    del_flag    = '0';

-- 6) 重算统计，保证列表 detail_count/job_no_count 与明细一致
UPDATE `sf_component_plan` p
SET p.detail_count = (
        SELECT COUNT(*) FROM `sf_component_plan_detail` d WHERE d.plan_id = p.plan_id AND d.del_flag = '0'
    ),
    p.job_no_count = (
        SELECT COUNT(DISTINCT d.job_no) FROM `sf_component_plan_detail` d WHERE d.plan_id = p.plan_id AND d.del_flag = '0'
    ),
    p.update_by = 'admin',
    p.update_time = NOW();

-- ----------------------------
-- 验证用查询（可选，手动执行以核对）
-- ----------------------------
-- SELECT plan_month, source_file_name, detail_count, job_no_count, remark FROM sf_component_plan ORDER BY plan_month;
-- SELECT p.plan_month, d.job_no, d.component_name, d.process_name, d.start_date, d.finish_date, d.work_area
--   FROM sf_component_plan p JOIN sf_component_plan_detail d ON d.plan_id = p.plan_id
--  ORDER BY p.plan_month, d.job_no, d.process_name;

-- ----------------------------
-- 回滚 SQL
-- ----------------------------
-- DELETE FROM `sf_component_plan_detail` WHERE plan_id IN (
--   SELECT plan_id FROM `sf_component_plan`
--   WHERE plan_month IN ('2026-04','2026-05','2026-06','2026-07')
-- );
-- DELETE FROM `sf_component_plan`
-- WHERE plan_month IN ('2026-04','2026-05','2026-06','2026-07');
