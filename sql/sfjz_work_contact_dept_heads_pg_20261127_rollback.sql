-- 先回退应用。已产生业务数据时先导出记忆表和 contact_id、involved_dept_head_json，再按主键恢复。
BEGIN;
DROP TABLE IF EXISTS sf_work_contact_dept_head_memory;
ALTER TABLE sf_work_contact DROP COLUMN IF EXISTS involved_dept_head_json;
COMMIT;
