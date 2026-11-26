-- 仅作用于执行连接的当前 schema；执行前必须核对实例、current_database() 与 current_schema()。
-- 本次交付脚本，不自动执行。先建表再部署配套后端/前端；不回填任何通知单。
BEGIN;
SELECT current_database() AS target_database, current_schema() AS target_schema;
CREATE TABLE IF NOT EXISTS sf_witness_notice_export_alias_config (
    template_type smallint PRIMARY KEY CHECK (template_type IN (0, 1, 2)),
    aliases_json jsonb NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(aliases_json) = 'object'),
    version integer NOT NULL DEFAULT 0 CHECK (version >= 0),
    create_user_id bigint,
    update_user_id bigint,
    create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    del_flag varchar(20) NOT NULL DEFAULT '0'
);
COMMENT ON TABLE sf_witness_notice_export_alias_config IS '通知单三类模板全局导出别名；首次在生成弹窗保存时建记录，不影响业务单据';
COMMENT ON COLUMN sf_witness_notice_export_alias_config.template_type IS '模板类型：0常规、1广核、2中核；全局唯一，不按用户或通知单区分';
COMMENT ON COLUMN sf_witness_notice_export_alias_config.aliases_json IS '稳定导出字段键到替代文本的JSON对象；字段增删不改表，空配置沿用原值';
COMMENT ON COLUMN sf_witness_notice_export_alias_config.version IS '乐观锁版本，内容变化时递增；生成时校验弹窗快照版本';
COMMENT ON COLUMN sf_witness_notice_export_alias_config.create_user_id IS '首次保存操作人的sys_user.user_id稳定ID；不存昵称';
COMMENT ON COLUMN sf_witness_notice_export_alias_config.update_user_id IS '最近保存操作人的sys_user.user_id稳定ID；不存昵称';
COMMENT ON COLUMN sf_witness_notice_export_alias_config.create_time IS '首次保存时间';
COMMENT ON COLUMN sf_witness_notice_export_alias_config.update_time IS '最近内容修改时间';
COMMENT ON COLUMN sf_witness_notice_export_alias_config.del_flag IS '逻辑删除标记：0有效；本功能不开放删除，仅支持清空别名';
-- 不预置三条数据：只读准备按类型返回空配置，只有弹窗保存才新建或修改记录。
COMMIT;
