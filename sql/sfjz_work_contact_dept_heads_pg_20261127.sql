BEGIN;
ALTER TABLE sf_work_contact ADD COLUMN IF NOT EXISTS involved_dept_head_json text;
COMMENT ON COLUMN sf_work_contact.involved_dept_head_json IS '涉及事业部负责人快照，NULL 未指定，[] 明确清空';
CREATE TABLE IF NOT EXISTS sf_work_contact_dept_head_memory (
    dept_id bigint PRIMARY KEY,
    dept_head_json text NOT NULL,
    update_by varchar(64),
    update_user_id bigint,
    update_time timestamp(0)
);
COMMENT ON TABLE sf_work_contact_dept_head_memory IS '按事业部共享的工作联系单负责人默认名单';
COMMIT;
