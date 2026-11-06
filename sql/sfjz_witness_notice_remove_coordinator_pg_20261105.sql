-- 见证通知节点2/3停用经办人员：仅清理出席信息JSON的coordinator键，不改表结构。
-- 仅交付、不自动执行；分别连接sfjzcms、sfjzcms_clean、sfjzcms_test后执行，脚本不切换数据库。
-- 覆盖全部状态及逻辑删除记录；仅处理含该键的JSON对象，保留其它键、空值及非对象数据。
-- 执行前按需备份受影响行；提交后无法从脚本恢复已删除值，只能从备份恢复。
BEGIN;
SET LOCAL lock_timeout = '10s';

SELECT current_database() AS database_name,
       count(*) FILTER (WHERE jsonb_typeof(customer_attend_json) = 'object'
                        AND customer_attend_json ? 'coordinator') AS customer_before,
       count(*) FILTER (WHERE jsonb_typeof(internal_attend_json) = 'object'
                        AND internal_attend_json ? 'coordinator') AS internal_before
FROM sf_witness_notice;

-- 分列定向更新，避免触碰未含废弃键的另一列；减键操作可重复执行。
UPDATE sf_witness_notice
SET customer_attend_json = customer_attend_json - 'coordinator'
WHERE jsonb_typeof(customer_attend_json) = 'object'
  AND customer_attend_json ? 'coordinator';

UPDATE sf_witness_notice
SET internal_attend_json = internal_attend_json - 'coordinator'
WHERE jsonb_typeof(internal_attend_json) = 'object'
  AND internal_attend_json ? 'coordinator';

-- 提交前核验：两项残留数均应为0；不重写已有流程日志或其它业务字段。
SELECT current_database() AS database_name,
       count(*) FILTER (WHERE jsonb_typeof(customer_attend_json) = 'object'
                        AND customer_attend_json ? 'coordinator') AS customer_remaining,
       count(*) FILTER (WHERE jsonb_typeof(internal_attend_json) = 'object'
                        AND internal_attend_json ? 'coordinator') AS internal_remaining
FROM sf_witness_notice;

COMMIT;
