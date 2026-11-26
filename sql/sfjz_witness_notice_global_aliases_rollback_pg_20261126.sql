-- 先恢复配套旧版前后端，再执行回滚。已有配置时主动拒绝，须先备份并另行确认恢复方案。
BEGIN;
SELECT current_database() AS target_database, current_schema() AS target_schema;
DO $$
BEGIN
    IF to_regclass('sf_witness_notice_export_alias_config') IS NOT NULL THEN
        IF EXISTS (SELECT 1 FROM sf_witness_notice_export_alias_config) THEN
            RAISE EXCEPTION '全局别名表已有用户配置，拒绝删除；请先备份并确认数据恢复方案';
        END IF;
        DROP TABLE sf_witness_notice_export_alias_config;
    END IF;
END $$;
COMMIT;
