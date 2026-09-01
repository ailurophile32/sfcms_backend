-- ----------------------------
-- M-03 生产调度计划验收测试数据
-- 目的：覆盖生产调度计划列表查询、详情明细、无明细提示、导入日志和软删除后的重复数据处理。
-- 依赖：已执行 sfjz_dispatch_plan.sql，且 4 张 M-03 表已存在。
-- 幂等：重复执行时，仅将本脚本创建的 M-03 测试计划软删除，再重新插入一批新数据。
-- ----------------------------

-- 1) 清理本脚本产生的活跃测试数据，使用软删除避免破坏审计痕迹。
UPDATE `sf_dispatch_plan_detail` d
JOIN `sf_dispatch_plan` p ON p.plan_id = d.plan_id
SET d.del_flag = CAST(d.detail_id AS CHAR),
    d.update_by = 'admin',
    d.update_time = NOW()
WHERE p.plan_cycle IN ('2026-07-M03-T01', '2026-07-M03-T02')
  AND p.meeting_title LIKE 'M-03测试-%'
  AND d.del_flag = '0';

UPDATE `sf_dispatch_import_log`
SET del_flag = CAST(log_id AS CHAR)
WHERE plan_cycle IN ('2026-07-M03-T01', '2026-07-M03-T02')
  AND meeting_title LIKE 'M-03测试-%'
  AND del_flag = '0';

UPDATE `sf_dispatch_plan`
SET del_flag = CAST(plan_id AS CHAR),
    update_by = 'admin',
    update_time = NOW()
WHERE plan_cycle IN ('2026-07-M03-T01', '2026-07-M03-T02')
  AND meeting_title LIKE 'M-03测试-%'
  AND del_flag = '0';

-- 2) 有制造作业计划明细的调度计划，用于列表、详情、复制、编辑和删除验证。
INSERT INTO `sf_dispatch_plan`
    (plan_cycle, meeting_title, source_file_name, manufacturing_plan_count,
     action_item_count, external_service_count, equipment_repair_count, staff_capability_count,
     del_flag, create_by, create_time, update_by, update_time, remark)
VALUES
    ('2026-07-M03-T01', 'M-03测试-7月第二周调度会纪要',
     'M-03生产调度计划导入测试数据.xlsx', 6, 2, 2, 1, 2,
     '0', 'admin', NOW(), 'admin', NOW(),
     '覆盖台账查询、详情明细、导入日志、复制草稿和软删除验证');

SET @m03_dispatch_plan_full_id := LAST_INSERT_ID();

INSERT INTO `sf_dispatch_plan_detail`
    (plan_id, job_no, product_type, production_line, process_name,
     plan_start_date, plan_finish_date, witness_plan_status, is_supervised,
     work_area, del_flag, create_by, create_time, update_by, update_time, remark)
VALUES
    (@m03_dispatch_plan_full_id, 'M03-JZ-2026-001', '汽轮机', '总装线', '转子装配',
     '2026-07-15', '2026-07-18', '0', 1, NULL, '0', 'admin', NOW(), 'admin', NOW(), '需纳入监造关注'),
    (@m03_dispatch_plan_full_id, 'M03-JZ-2026-001', '汽轮机', '总装线', '动平衡试验',
     '2026-07-19', '2026-07-21', '0', 1, NULL, '0', 'admin', NOW(), 'admin', NOW(), '关键试验工序'),
    (@m03_dispatch_plan_full_id, 'M03-JZ-2026-002', '发电机', '线圈线', '定子嵌线',
     '2026-07-16', '2026-07-24', '0', 0, NULL, '0', 'admin', NOW(), 'admin', NOW(), '普通制造作业'),
    (@m03_dispatch_plan_full_id, 'M03-JZ-2026-003', '发电机', '电装线', '电气试验',
     '2026-07-20', '2026-07-22', '0', 1, NULL, '0', 'admin', NOW(), 'admin', NOW(), '后续可关联厂内见证计划'),
    (@m03_dispatch_plan_full_id, 'M03-JZ-2026-004', '泵组', '金工线', '精加工',
     '2026-07-17', '2026-07-20', '0', 0, NULL, '0', 'admin', NOW(), 'admin', NOW(), '用于列表筛选'),
    (@m03_dispatch_plan_full_id, 'M03-JZ-2026-005', '控制柜', '装配线', '出厂检验',
     '2026-07-23', '2026-07-25', '0', 1, NULL, '0', 'admin', NOW(), 'admin', NOW(), '用于是否监造展示');

INSERT INTO `sf_dispatch_import_log`
    (plan_id, plan_cycle, meeting_title, file_name, total_rows, success_rows, skipped_rows,
     error_count, import_status, oper_name, import_time, del_flag, remark)
VALUES
    (@m03_dispatch_plan_full_id, '2026-07-M03-T01', 'M-03测试-7月第二周调度会纪要',
     'M-03生产调度计划导入测试数据.xlsx', 9, 6, 3, 3, '1',
     'admin', NOW(), '0', '测试数据：部分成功，包含 3 条行级错误');

SET @m03_dispatch_log_id := LAST_INSERT_ID();

INSERT INTO `sf_dispatch_import_log_error`
    (log_id, `row_number`, job_no, reason, create_time)
VALUES
    (@m03_dispatch_log_id, 8, NULL, '工号不能为空', NOW()),
    (@m03_dispatch_log_id, 9, 'M03-ERR-002', '计划完工日期不能早于计划开始日期', NOW()),
    (@m03_dispatch_log_id, 10, 'M03-ERR-003', '是否监造只能填写是/否或Y/N', NOW());

-- 3) 无制造作业计划明细的调度计划，用于详情页“暂无数据”提示验证。
INSERT INTO `sf_dispatch_plan`
    (plan_cycle, meeting_title, source_file_name, manufacturing_plan_count,
     action_item_count, external_service_count, equipment_repair_count, staff_capability_count,
     del_flag, create_by, create_time, update_by, update_time, remark)
VALUES
    ('2026-07-M03-T02', 'M-03测试-无明细调度会纪要',
     'M-03无明细测试.xlsx', 0, 0, 0, 0, 0,
     '0', 'admin', NOW(), 'admin', NOW(),
     '用于验证详情页无明细时明确提示暂无数据');

-- ----------------------------
-- 验证用查询（可选，手动执行）
-- ----------------------------
-- SELECT plan_id, plan_cycle, meeting_title, source_file_name, manufacturing_plan_count,
--        action_item_count, external_service_count, equipment_repair_count, staff_capability_count, del_flag
--   FROM sf_dispatch_plan
--  WHERE plan_cycle IN ('2026-07-M03-T01', '2026-07-M03-T02')
--  ORDER BY plan_cycle, plan_id;
--
-- SELECT p.plan_cycle, d.job_no, d.product_type, d.production_line, d.process_name,
--        d.plan_start_date, d.plan_finish_date, d.witness_plan_status, d.is_supervised, d.work_area
--   FROM sf_dispatch_plan p
--   JOIN sf_dispatch_plan_detail d ON d.plan_id = p.plan_id
--  WHERE p.plan_cycle = '2026-07-M03-T01'
--    AND p.del_flag = '0'
--    AND d.del_flag = '0'
--  ORDER BY d.job_no, d.plan_start_date;
--
-- SELECT log_id, plan_cycle, meeting_title, total_rows, success_rows, skipped_rows,
--        error_count, import_status, del_flag
--   FROM sf_dispatch_import_log
--  WHERE plan_cycle = '2026-07-M03-T01'
--  ORDER BY log_id DESC;
--
-- SELECT e.log_id, e.row_number, e.job_no, e.reason
--   FROM sf_dispatch_import_log_error e
--   JOIN sf_dispatch_import_log l ON l.log_id = e.log_id
--  WHERE l.plan_cycle = '2026-07-M03-T01'
--  ORDER BY e.error_id;

-- ----------------------------
-- 回滚 SQL
-- ----------------------------
-- UPDATE `sf_dispatch_plan_detail` d
-- JOIN `sf_dispatch_plan` p ON p.plan_id = d.plan_id
-- SET d.del_flag = CAST(d.detail_id AS CHAR),
--     d.update_by = 'admin',
--     d.update_time = NOW()
-- WHERE p.plan_cycle IN ('2026-07-M03-T01', '2026-07-M03-T02')
--   AND p.meeting_title LIKE 'M-03测试-%';
--
-- UPDATE `sf_dispatch_import_log`
-- SET del_flag = CAST(log_id AS CHAR)
-- WHERE plan_cycle IN ('2026-07-M03-T01', '2026-07-M03-T02')
--   AND meeting_title LIKE 'M-03测试-%';
--
-- UPDATE `sf_dispatch_plan`
-- SET del_flag = CAST(plan_id AS CHAR),
--     update_by = 'admin',
--     update_time = NOW()
-- WHERE plan_cycle IN ('2026-07-M03-T01', '2026-07-M03-T02')
--   AND meeting_title LIKE 'M-03测试-%';
