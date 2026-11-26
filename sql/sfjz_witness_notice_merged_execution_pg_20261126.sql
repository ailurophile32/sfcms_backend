-- 仅交付脚本。执行前核实目标环境/实例/数据库及 public 下实际结构，按项目规则授权后执行。
-- 不迁移旧通知、实例、快照和流程定义；上线前由管理员重配并发布两类新版流程。
BEGIN;
CREATE TABLE IF NOT EXISTS public.sf_work_area_quality_user (
    config_id bigint NOT NULL,
    user_id bigint NOT NULL,
    CONSTRAINT sf_work_area_quality_user_pkey PRIMARY KEY (config_id, user_id)
);
COMMENT ON TABLE public.sf_work_area_quality_user IS '工区质控人员关联，与原关联人员独立维护';
COMMENT ON COLUMN public.sf_work_area_quality_user.config_id IS '工区人员配置ID，逻辑关联sf_work_area_staff.config_id';
COMMENT ON COLUMN public.sf_work_area_quality_user.user_id IS '质控人员系统用户ID，逻辑关联sys_user.user_id';
COMMENT ON COLUMN public.sf_witness_notice.stage IS '阶段（0见证通知信息录入 1客户出席人员安排 2内部出席安排及见证执行 3审核关闭 4完成）';
COMMENT ON COLUMN public.sf_witness_notice.progress IS '流程进度（0、25、50、75、100）';
COMMIT;
