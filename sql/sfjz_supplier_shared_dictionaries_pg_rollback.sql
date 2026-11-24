-- 与正向脚本配套；仅恢复本批次字典和引用，业务字段从未迁移，不作回填。
-- 适用于任意数据库名的 PostgreSQL/public；执行前核对实际连接和本批次迁移备份。
-- 上线后发生人工字典维护时拒绝自动覆盖；回滚应用代码与字典需协调进行。
BEGIN;
SET LOCAL search_path = public, pg_temp;
SET LOCAL lock_timeout = '10s';
SET LOCAL statement_timeout = '30s';
DO $$
BEGIN
    IF current_schema() <> 'public' THEN
        RAISE EXCEPTION '拒绝执行：目标 schema 必须为 public';
    END IF;
    IF to_regclass('sfjz_supplier_dict_backup_20261123.state') IS NULL THEN
        RAISE EXCEPTION '迁移备份不存在，不能回滚';
    END IF;
END $$;
LOCK TABLE sf_dict_type, sf_dict_data, sf_dict_ref IN SHARE ROW EXCLUSIVE MODE;
DO $$
DECLARE
    migration_time timestamp(0);
    actor_name varchar(64);
BEGIN
    SELECT applied_at, audit_name INTO migration_time, actor_name FROM sfjz_supplier_dict_backup_20261123.state WHERE rolled_back_at IS NULL;
    IF NOT FOUND THEN RETURN; END IF; -- 重复回滚不再操作。
    IF EXISTS (
        SELECT 1 FROM sfjz_supplier_dict_backup_20261123.types b LEFT JOIN sf_dict_type t USING (dict_id)
        WHERE to_jsonb(t) IS DISTINCT FROM (to_jsonb(b) || jsonb_build_object(
            'status', '1', 'del_flag', b.dict_id::text, 'update_by', actor_name, 'update_user_id', 1, 'update_time', migration_time))
    ) OR EXISTS (
        SELECT 1 FROM sfjz_supplier_dict_backup_20261123.items b LEFT JOIN sf_dict_data d USING (dict_code)
        WHERE to_jsonb(d) IS DISTINCT FROM CASE WHEN b.del_flag = '0' THEN to_jsonb(b) || jsonb_build_object(
            'status', '1', 'del_flag', b.dict_code::text, 'update_by', actor_name, 'update_user_id', 1, 'update_time', migration_time)
            ELSE to_jsonb(b) END
    ) OR EXISTS (
        SELECT 1 FROM sfjz_supplier_dict_backup_20261123.added_refs b LEFT JOIN sf_dict_ref r USING (ref_id)
        WHERE to_jsonb(r) IS DISTINCT FROM to_jsonb(b)
    ) OR EXISTS (
        SELECT 1 FROM sf_dict_type t JOIN sfjz_supplier_dict_backup_20261123.types b ON t.dict_type = b.dict_type
        WHERE t.del_flag = '0' AND t.dict_id <> b.dict_id
    ) OR EXISTS (
        SELECT 1 FROM sf_dict_ref r JOIN sfjz_supplier_dict_backup_20261123.refs b
        ON r.ref_id = b.ref_id OR (r.dict_id = b.dict_id AND r.menu_id = b.menu_id)
    ) THEN
        RAISE EXCEPTION '迁移后字典或引用已变化，请人工核对备份，拒绝自动覆盖';
    END IF;
    UPDATE sf_dict_type t SET status = b.status, del_flag = b.del_flag,
        update_by = b.update_by, update_user_id = b.update_user_id, update_time = b.update_time
        FROM sfjz_supplier_dict_backup_20261123.types b WHERE t.dict_id = b.dict_id;
    UPDATE sf_dict_data d SET status = b.status, del_flag = b.del_flag,
        update_by = b.update_by, update_user_id = b.update_user_id, update_time = b.update_time
        FROM sfjz_supplier_dict_backup_20261123.items b WHERE d.dict_code = b.dict_code AND b.del_flag = '0';
    DELETE FROM sf_dict_ref WHERE ref_id IN (SELECT ref_id FROM sfjz_supplier_dict_backup_20261123.added_refs);
    INSERT INTO sf_dict_ref OVERRIDING SYSTEM VALUE SELECT * FROM sfjz_supplier_dict_backup_20261123.refs;
    UPDATE sfjz_supplier_dict_backup_20261123.state SET rolled_back_at = date_trunc('second', current_timestamp)::timestamp;
END $$;
COMMIT;
