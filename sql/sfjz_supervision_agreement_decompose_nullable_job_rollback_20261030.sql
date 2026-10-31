-- 回滚：监造协议台账工号可空与“见证计划分解情况”自动计算（PostgreSQL），2026-10-30。
-- 1. 从升级前备份表还原全部台账的原分解情况；需同时回退应用代码，否则写入时仍会被系统重算。
-- 2. 恢复 factory_job_no_capacity 的 NOT NULL：存在空工号台账时脚本会报错终止，需先补填工号。
-- 回滚后“协议未签订”提醒由应用定时对账按还原后的状态自动生成或关闭。

-- 执行前检查：备份表必须存在且有数据；空工号台账必须为 0（含已删除记录）。
SELECT count(*) AS backup_rows FROM sf_supervision_agreement_decompose_bak_20261030;
SELECT agreement_id, project_name, del_flag
FROM sf_supervision_agreement
WHERE factory_job_no_capacity IS NULL
ORDER BY agreement_id;

BEGIN;

UPDATE sf_supervision_agreement a
SET decompose_status = b.decompose_status
FROM sf_supervision_agreement_decompose_bak_20261030 b
WHERE b.agreement_id = a.agreement_id
  AND a.decompose_status IS DISTINCT FROM b.decompose_status;

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM sf_supervision_agreement WHERE factory_job_no_capacity IS NULL) THEN
        RAISE EXCEPTION '存在厂内工号及容量为空的监造协议台账，请先补填工号后再回滚';
    END IF;
END $$;
ALTER TABLE sf_supervision_agreement ALTER COLUMN factory_job_no_capacity SET NOT NULL;

COMMIT;

-- 执行后验证：与备份不一致的台账应为 0。
SELECT count(*) AS mismatched_rows
FROM sf_supervision_agreement a
INNER JOIN sf_supervision_agreement_decompose_bak_20261030 b ON b.agreement_id = a.agreement_id
WHERE a.decompose_status IS DISTINCT FROM b.decompose_status;

-- 确认无需再次回滚后，可删除备份表：
-- DROP TABLE sf_supervision_agreement_decompose_bak_20261030;
