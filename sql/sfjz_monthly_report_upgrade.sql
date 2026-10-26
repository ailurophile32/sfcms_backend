-- 月报管理安装：新增月报与驻厂人员两张表，新增“月报管理”菜单及按钮权限。不修改任何既有业务表。
-- 只定义菜单，不自动授予业务角色；在维护窗口串行执行。菜单 ID 严格取当前 MAX+1 逐个递增。
-- 回滚：sfjz_monthly_report_rollback.sql

CREATE TABLE IF NOT EXISTS `sf_monthly_report` (
  `report_id`        bigint NOT NULL AUTO_INCREMENT COMMENT '月报ID',
  `report_year`      smallint NOT NULL COMMENT '报告年份',
  `report_month`     tinyint NOT NULL COMMENT '报告月份（1-12）',
  `received_month`   int NULL DEFAULT NULL COMMENT '本月收到合同信息数；NULL表示未填写',
  `received_ytd`     int NULL DEFAULT NULL COMMENT '年累计收到合同信息数；NULL表示未填写',
  `bid_month`        int NULL DEFAULT NULL COMMENT '本月投标配合次数；NULL表示未填写',
  `bid_ytd`          int NULL DEFAULT NULL COMMENT '年累计投标配合次数；NULL表示未填写',
  `new_projects`     int NULL DEFAULT NULL COMMENT '本月新签项目数；NULL表示未填写',
  `signed_ytd`       int NULL DEFAULT NULL COMMENT '年累计已签监造协议数；NULL表示未填写',
  `pending_projects` int NULL DEFAULT NULL COMMENT '待签项目数（补充信息，不计入新签）；NULL表示未填写',
  `summary_text`     text NULL COMMENT '本月工作概述（最多3000字）',
  `issue_text`       text NULL COMMENT '问题与跟踪事项（最多3000字）',
  `next_plan_text`   text NULL COMMENT '下月工作安排（最多3000字）',
  `notes`            varchar(1000) NULL DEFAULT NULL COMMENT '数据来源、修订原因或口径说明',
  `attachment_json`  text NULL COMMENT '来源附件元数据JSON数组',
  `snapshot_json`    longtext NOT NULL COMMENT '系统统计快照JSON（新建/刷新系统数据时生成）',
  `snapshot_time`    datetime NOT NULL COMMENT '系统统计快照生成时间',
  `revision`         int NOT NULL DEFAULT 0 COMMENT '乐观并发版本号',
  `del_flag`         varchar(20) NOT NULL DEFAULT '0' COMMENT '删除标记：0未删除，删除后写入本行自增主键值',
  `create_by`        varchar(64) NULL DEFAULT '' COMMENT '创建者账号',
  `create_time`      datetime NULL DEFAULT NULL COMMENT '创建时间',
  `update_by`        varchar(64) NULL DEFAULT '' COMMENT '更新者账号',
  `update_time`      datetime NULL DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`report_id`) USING BTREE,
  UNIQUE INDEX `uk_sf_monthly_report_period` (`report_year` ASC, `report_month` ASC, `del_flag` ASC) USING BTREE
    COMMENT '同一月份只允许一份有效月报'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='监造管理月报';

CREATE TABLE IF NOT EXISTS `sf_monthly_report_staff` (
  `staff_id`        bigint NOT NULL AUTO_INCREMENT COMMENT '驻厂人员行ID',
  `report_id`       bigint NOT NULL COMMENT '月报ID（sf_monthly_report.report_id）',
  `unit_name`       varchar(80) NOT NULL DEFAULT '' COMMENT '监造单位名称',
  `resident_count`  int NULL DEFAULT NULL COMMENT '月末常驻人数；NULL表示未填写',
  `temporary_count` int NULL DEFAULT NULL COMMENT '月末临时人数；NULL表示未填写',
  `added_count`     int NULL DEFAULT NULL COMMENT '本月新增人数（期间数，不与月末相加）；NULL表示未填写',
  `sort_order`      int NOT NULL DEFAULT 0 COMMENT '排序号，越小越靠前',
  `del_flag`        varchar(20) NOT NULL DEFAULT '0' COMMENT '删除标记：0未删除，删除后写入本行自增主键值',
  `create_by`       varchar(64) NULL DEFAULT '' COMMENT '创建者账号',
  `create_time`     datetime NULL DEFAULT NULL COMMENT '创建时间',
  `update_by`       varchar(64) NULL DEFAULT '' COMMENT '更新者账号',
  `update_time`     datetime NULL DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`staff_id`) USING BTREE,
  INDEX `idx_sf_monthly_report_staff_report` (`report_id` ASC, `del_flag` ASC) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='月报驻厂监造人员（分单位）';

START TRANSACTION;
SET @monthly_report_exists := (SELECT COUNT(*) FROM sys_menu
  WHERE perms = 'statistics:monthlyReport:list' OR component = 'statistics/monthlyReport/index');
SET @monthly_report_menu_id := (SELECT COALESCE(MAX(menu_id), 0) + 1 FROM sys_menu);
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name,
  is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
SELECT @monthly_report_menu_id, '月报管理', 0, 21, 'monthly-report', 'statistics/monthlyReport/index', '', '',
  1, 0, 'C', '0', '0', 'statistics:monthlyReport:list', 'date', 'monthly_report_init', NOW(), '', NULL,
  '监造管理月报：sfjz_monthly_report_upgrade'
WHERE @monthly_report_exists = 0;
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, query, route_name,
  is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
SELECT @monthly_report_menu_id + 1, '月报查看', @monthly_report_menu_id, 1, '#', '', '', '', 1, 0,
  'F', '0', '0', 'statistics:monthlyReport:query', '#', 'monthly_report_init', NOW(), '', NULL, ''
WHERE @monthly_report_exists = 0
UNION ALL
SELECT @monthly_report_menu_id + 2, '月报新建', @monthly_report_menu_id, 2, '#', '', '', '', 1, 0,
  'F', '0', '0', 'statistics:monthlyReport:add', '#', 'monthly_report_init', NOW(), '', NULL, ''
WHERE @monthly_report_exists = 0
UNION ALL
SELECT @monthly_report_menu_id + 3, '月报编辑', @monthly_report_menu_id, 3, '#', '', '', '', 1, 0,
  'F', '0', '0', 'statistics:monthlyReport:edit', '#', 'monthly_report_init', NOW(), '', NULL, ''
WHERE @monthly_report_exists = 0
UNION ALL
SELECT @monthly_report_menu_id + 4, '月报导出', @monthly_report_menu_id, 4, '#', '', '', '', 1, 0,
  'F', '0', '0', 'statistics:monthlyReport:export', '#', 'monthly_report_init', NOW(), '', NULL, ''
WHERE @monthly_report_exists = 0;
COMMIT;

-- 若已存在同权限或同组件但配置不同的菜单，只报告冲突，不覆盖已配置菜单。
SELECT menu_id, menu_name, menu_type, path, component, perms,
  CASE WHEN menu_type = 'F' OR (path = 'monthly-report' AND component = 'statistics/monthlyReport/index')
       THEN '定义就绪；通过角色管理授权后重新登录'
       ELSE '菜单冲突：请核对，脚本未覆盖已有配置' END AS check_result
FROM sys_menu WHERE perms LIKE 'statistics:monthlyReport:%' OR component = 'statistics/monthlyReport/index'
ORDER BY menu_id;

-- 执行计划核对（统计看板新增查询，需在真实数据上确认）：
-- 在制机组：期望 d 走 idx_sdpd_job 或全表扫描后 group by；数据量大时评估 (del_flag, plan_start_date, plan_finish_date) 索引。
-- EXPLAIN SELECT d.job_no, MIN(d.plan_start_date), MAX(d.plan_finish_date) FROM sf_dispatch_plan_detail d
--   JOIN sf_dispatch_plan p ON p.plan_id = d.plan_id AND p.del_flag = '0'
--   WHERE d.del_flag = '0' AND d.job_no <> '' AND d.plan_start_date <= '2026-09-30' AND d.plan_finish_date >= '2026-09-01'
--   GROUP BY d.job_no;
-- 产品分类子查询：期望 a 命中以 factory_job_no_capacity 为前缀的有效台账唯一索引。
-- EXPLAIN SELECT MAX(a.is_nuclear) FROM sf_supervision_agreement a WHERE a.factory_job_no_capacity = 'B1000W30C169' AND a.del_flag = '0';
