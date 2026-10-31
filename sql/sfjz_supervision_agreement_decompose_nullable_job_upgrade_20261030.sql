-- 监造协议台账升级（PostgreSQL），2026-10-30：
--   1. 厂内工号及容量允许为空：去掉 factory_job_no_capacity 的 NOT NULL，空工号存 NULL
--      （唯一索引允许多条 NULL，因此多条空工号台账不会冲突；有值时仍全局唯一）。
--   2. “见证计划分解情况”改为系统自动计算：工号非空，且（去除首尾空格后）出现在有效生产调度计划明细
--      （父计划也有效）或有效厂内见证计划中，即为已分解 '2'，否则为未分解 '0'；停用原“部分分解” '1'。
-- 不新增索引；升级前全量备份分解情况原值到 sf_supervision_agreement_decompose_bak_20261030，
-- 回滚使用 sfjz_supervision_agreement_decompose_nullable_job_rollback_20261030.sql。
-- “协议未签订”提醒由应用定时对账（NotificationReconcileQuartzJob）按新状态自动生成或关闭，本脚本不直接写通知表。

-- ============================================================
-- 执行前检查（只读，建议先单独执行确认结果）
-- ============================================================

-- 1. 分解情况变化预览：旧值 -> 新值 -> 条数
SELECT a.decompose_status AS old_status,
       CASE WHEN btrim(a.factory_job_no_capacity) <> '' AND (
                EXISTS (SELECT 1
                        FROM sf_dispatch_plan_detail d
                        INNER JOIN sf_dispatch_plan p ON p.plan_id = d.plan_id AND p.del_flag = '0'
                        WHERE d.del_flag = '0'
                          AND btrim(d.job_no) = btrim(a.factory_job_no_capacity))
                OR EXISTS (SELECT 1
                           FROM sf_internal_witness_plan w
                           WHERE w.del_flag = '0'
                             AND btrim(w.job_no) = btrim(a.factory_job_no_capacity)))
            THEN '2' ELSE '0' END AS new_status,
       count(*) AS agreement_count
FROM sf_supervision_agreement a
WHERE a.del_flag = '0'
GROUP BY 1, 2
ORDER BY 1, 2;

-- 2. 工号含首尾空格的历史数据：运行时三个模块写入均已去空格并按等值匹配，
--    这些历史行只在本脚本中按去空格兼容；数量不为 0 时建议另行清洗。
SELECT 'sf_supervision_agreement' AS table_name, count(*) AS untrimmed_count
FROM sf_supervision_agreement WHERE del_flag = '0' AND factory_job_no_capacity <> btrim(factory_job_no_capacity)
UNION ALL
SELECT 'sf_dispatch_plan_detail', count(*)
FROM sf_dispatch_plan_detail WHERE del_flag = '0' AND job_no <> btrim(job_no)
UNION ALL
SELECT 'sf_internal_witness_plan', count(*)
FROM sf_internal_witness_plan WHERE del_flag = '0' AND job_no <> btrim(job_no);

-- 3. 工号为空串的历史台账（理论上应为 0；升级会统一改为 NULL）
SELECT count(*) AS blank_job_count
FROM sf_supervision_agreement WHERE factory_job_no_capacity IS NOT NULL AND btrim(factory_job_no_capacity) = '';

-- 4. 升级后将新触发“协议未签订”提醒的协议数（每条协议按提醒规则接收人各生成一条通知）：
--    重算为已分解，且签订情况属于 sf_agreement_risk_status 风险字典，口径与 SysNotificationMapper.reconcileAgreementUnsigned 一致。
SELECT count(*) AS risk_agreement_count
FROM sf_supervision_agreement a
WHERE a.del_flag = '0'
  AND btrim(a.factory_job_no_capacity) <> ''
  AND (EXISTS (SELECT 1
               FROM sf_dispatch_plan_detail d
               INNER JOIN sf_dispatch_plan p ON p.plan_id = d.plan_id AND p.del_flag = '0'
               WHERE d.del_flag = '0'
                 AND btrim(d.job_no) = btrim(a.factory_job_no_capacity))
       OR EXISTS (SELECT 1
                  FROM sf_internal_witness_plan w
                  WHERE w.del_flag = '0'
                    AND btrim(w.job_no) = btrim(a.factory_job_no_capacity)))
  AND EXISTS (SELECT 1
              FROM sys_dict_data dd
              WHERE dd.dict_type = 'sf_agreement_risk_status' AND dd.status = '0' AND dd.del_flag = '0'
                AND sfjz_mysql_unsigned(dd.dict_value) = a.agreement_status);

-- ============================================================
-- 升级
-- ============================================================
BEGIN;

-- 工号允许为空；空串统一为 NULL，避免唯一索引把多条空工号视为重复。
ALTER TABLE sf_supervision_agreement ALTER COLUMN factory_job_no_capacity DROP NOT NULL;
COMMENT ON COLUMN sf_supervision_agreement.factory_job_no_capacity
    IS '厂内工号及容量；允许为空（NULL），有值时在有效台账中全局唯一';
UPDATE sf_supervision_agreement
SET factory_job_no_capacity = NULL
WHERE factory_job_no_capacity IS NOT NULL AND btrim(factory_job_no_capacity) = '';

-- 仅首次执行时备份，重复执行升级不会覆盖最初的原值。
DO $$
BEGIN
    IF to_regclass('public.sf_supervision_agreement_decompose_bak_20261030') IS NULL THEN
        CREATE TABLE public.sf_supervision_agreement_decompose_bak_20261030 AS
            SELECT agreement_id, decompose_status
            FROM public.sf_supervision_agreement;
        ALTER TABLE public.sf_supervision_agreement_decompose_bak_20261030 ADD PRIMARY KEY (agreement_id);
        COMMENT ON TABLE public.sf_supervision_agreement_decompose_bak_20261030
            IS '监造协议分解情况自动计算升级前备份（2026-10-30），供回滚脚本使用；确认无需回滚后可删除';
    END IF;
END $$;

UPDATE sf_supervision_agreement a
SET decompose_status = t.new_status
FROM (
    SELECT s.agreement_id,
           CASE WHEN s.factory_job_no_capacity IS NOT NULL AND btrim(s.factory_job_no_capacity) <> '' AND (
                    EXISTS (SELECT 1
                            FROM sf_dispatch_plan_detail d
                            INNER JOIN sf_dispatch_plan p ON p.plan_id = d.plan_id AND p.del_flag = '0'
                            WHERE d.del_flag = '0'
                              AND btrim(d.job_no) = btrim(s.factory_job_no_capacity))
                    OR EXISTS (SELECT 1
                               FROM sf_internal_witness_plan w
                               WHERE w.del_flag = '0'
                                 AND btrim(w.job_no) = btrim(s.factory_job_no_capacity)))
                THEN '2' ELSE '0' END AS new_status
    FROM sf_supervision_agreement s
    WHERE s.del_flag = '0'
) t
WHERE a.agreement_id = t.agreement_id
  AND a.decompose_status IS DISTINCT FROM t.new_status;

COMMIT;

-- 执行后验证：有效协议只应存在 '0'、'2' 两种值。
SELECT decompose_status, count(*) FROM sf_supervision_agreement WHERE del_flag = '0' GROUP BY decompose_status ORDER BY 1;
