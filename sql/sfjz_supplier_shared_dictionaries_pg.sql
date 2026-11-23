-- 目标：47.120.64.188:15432 / sfjzcms_dev / public；用户已授权在开发库执行。
-- 仅调整字典和菜单引用。所有业务字段保持原样，不转换历史编码、不补入供方独有项。
-- 备份保留在 sfjz_supplier_dict_backup_20261123，供配套回滚使用，不是业务表。
BEGIN;
SET LOCAL search_path = public, pg_temp;
SET LOCAL lock_timeout = '10s';
SET LOCAL statement_timeout = '30s';
DO $$
BEGIN
    IF current_database() <> 'sfjzcms_dev' OR current_schema() <> 'public' THEN
        RAISE EXCEPTION '拒绝执行：目标必须为 sfjzcms_dev/public';
    END IF;
END $$;
LOCK TABLE sf_dict_type, sf_dict_data, sf_dict_ref IN SHARE ROW EXCLUSIVE MODE;
CREATE SCHEMA IF NOT EXISTS sfjz_supplier_dict_backup_20261123;
CREATE TABLE IF NOT EXISTS sfjz_supplier_dict_backup_20261123.state (
    singleton boolean PRIMARY KEY CHECK (singleton),
    applied_at timestamp(0) NOT NULL,
    rolled_back_at timestamp(0),
    audit_name varchar(64) NOT NULL,
    shared_items_digest text NOT NULL
);
CREATE TABLE IF NOT EXISTS sfjz_supplier_dict_backup_20261123.types AS SELECT * FROM sf_dict_type WITH NO DATA;
CREATE TABLE IF NOT EXISTS sfjz_supplier_dict_backup_20261123.items AS SELECT * FROM sf_dict_data WITH NO DATA;
CREATE TABLE IF NOT EXISTS sfjz_supplier_dict_backup_20261123.refs AS SELECT * FROM sf_dict_ref WITH NO DATA;
CREATE TABLE IF NOT EXISTS sfjz_supplier_dict_backup_20261123.added_refs AS SELECT * FROM sf_dict_ref WITH NO DATA;

DO $$
DECLARE
    migration_time timestamp(0) := date_trunc('second', current_timestamp)::timestamp;
    actor_name varchar(64);
BEGIN
    IF EXISTS (SELECT 1 FROM sfjz_supplier_dict_backup_20261123.state) THEN
        IF EXISTS (SELECT 1 FROM sfjz_supplier_dict_backup_20261123.state WHERE rolled_back_at IS NOT NULL) THEN
            RAISE EXCEPTION '本批次已回滚；重新实施前必须另建备份批次';
        END IF;
        RETURN; -- 已提交的迁移不重复备份或修改。
    END IF;
    IF (SELECT count(*) FROM sf_dict_type WHERE dict_type IN ('plan_process', 'witness_point')
        AND status = '0' AND del_flag = '0') <> 2 THEN
        RAISE EXCEPTION '两类厂内共用字典必须存在且启用';
    END IF;
    IF (SELECT count(*) FROM sf_dict_type WHERE dict_type IN ('customer_witness_process', 'customer_witness_point')
        AND del_flag = '0') <> 2 THEN
        RAISE EXCEPTION '两类待移除供方字典缺失或已被其它操作删除';
    END IF;
    IF (SELECT count(*) FROM sys_menu WHERE menu_type = 'C' AND status = '0' AND perms IN (
        'planManagement:supplierNuclearQualityPlan:list',
        'planManagement:supplierWitnessPlan:list',
        'planManagement:supplierWitnessNotice:list')) <> 3 THEN
        RAISE EXCEPTION '供方三个菜单必须各有一个启用入口';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM sys_user WHERE user_id = 1 AND user_name = 'admin' AND del_flag = '0') THEN
        RAISE EXCEPTION '迁移审计账号 admin(1) 不存在';
    END IF;
    -- 审计触发器按用户 ID 写昵称；保存同一显示名供回滚比较，避免硬编码昵称。
    SELECT coalesce(nullif(nick_name, ''), user_name) INTO actor_name FROM sys_user WHERE user_id = 1;

    INSERT INTO sfjz_supplier_dict_backup_20261123.types
        SELECT * FROM sf_dict_type WHERE dict_type IN ('customer_witness_process', 'customer_witness_point') AND del_flag = '0';
    INSERT INTO sfjz_supplier_dict_backup_20261123.items
        SELECT d.* FROM sf_dict_data d JOIN sfjz_supplier_dict_backup_20261123.types t USING (dict_id);
    INSERT INTO sfjz_supplier_dict_backup_20261123.refs
        SELECT r.* FROM sf_dict_ref r JOIN sfjz_supplier_dict_backup_20261123.types t USING (dict_id);
    INSERT INTO sfjz_supplier_dict_backup_20261123.state
        SELECT true, migration_time, NULL, actor_name, md5(coalesce(string_agg(to_jsonb(d)::text, '|' ORDER BY d.dict_code), ''))
        FROM sf_dict_data d JOIN sf_dict_type t USING (dict_id)
        WHERE t.dict_type IN ('plan_process', 'witness_point') AND t.del_flag = '0';

    -- 显式扩充两个共用字典到三个供方菜单，不能仅依赖旧字典已有引用。
    WITH mapping(old_type, shared_type) AS (
        VALUES ('customer_witness_process', 'plan_process'), ('customer_witness_point', 'witness_point')
    ), required_refs AS (
        SELECT shared.dict_id, menu.menu_id
        FROM sf_dict_type shared CROSS JOIN sys_menu menu
        WHERE shared.dict_type IN ('plan_process', 'witness_point') AND shared.del_flag = '0'
          AND menu.menu_type = 'C' AND menu.status = '0' AND menu.perms IN (
              'planManagement:supplierNuclearQualityPlan:list',
              'planManagement:supplierWitnessPlan:list',
              'planManagement:supplierWitnessNotice:list')
        UNION
        SELECT shared.dict_id, old.menu_id
        FROM mapping m JOIN sfjz_supplier_dict_backup_20261123.types old ON old.dict_type = m.old_type
        JOIN sf_dict_type shared ON shared.dict_type = m.shared_type AND shared.del_flag = '0'
        UNION
        SELECT shared.dict_id, r.menu_id
        FROM mapping m JOIN sfjz_supplier_dict_backup_20261123.types old ON old.dict_type = m.old_type
        JOIN sfjz_supplier_dict_backup_20261123.refs r ON r.dict_id = old.dict_id
        JOIN sf_dict_type shared ON shared.dict_type = m.shared_type AND shared.del_flag = '0'
    ), inserted AS (
        INSERT INTO sf_dict_ref (dict_id, menu_id, create_by, create_user_id, create_time)
        SELECT dict_id, menu_id, actor_name, 1, migration_time FROM required_refs
        ORDER BY dict_id, menu_id
        ON CONFLICT (dict_id, menu_id) DO NOTHING RETURNING *
    ) INSERT INTO sfjz_supplier_dict_backup_20261123.added_refs SELECT * FROM inserted;

    DELETE FROM sf_dict_ref WHERE dict_id IN (SELECT dict_id FROM sfjz_supplier_dict_backup_20261123.types);
    UPDATE sf_dict_data SET status = '1', del_flag = dict_code::text,
        update_by = actor_name, update_user_id = 1, update_time = migration_time
        WHERE dict_id IN (SELECT dict_id FROM sfjz_supplier_dict_backup_20261123.types) AND del_flag = '0';
    UPDATE sf_dict_type SET status = '1', del_flag = dict_id::text,
        update_by = actor_name, update_user_id = 1, update_time = migration_time
        WHERE dict_id IN (SELECT dict_id FROM sfjz_supplier_dict_backup_20261123.types) AND del_flag = '0';
END $$;

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM sf_dict_type WHERE dict_type IN ('customer_witness_process', 'customer_witness_point') AND del_flag = '0')
       OR EXISTS (SELECT 1 FROM sf_dict_ref WHERE dict_id IN (SELECT dict_id FROM sfjz_supplier_dict_backup_20261123.types))
       OR EXISTS (SELECT 1 FROM sf_dict_data WHERE dict_id IN (SELECT dict_id FROM sfjz_supplier_dict_backup_20261123.types) AND del_flag = '0') THEN
        RAISE EXCEPTION '旧供方字典或引用仍有效，整批回滚';
    END IF;
    IF (SELECT count(*) FROM sf_dict_ref r JOIN sf_dict_type t USING (dict_id)
        JOIN sys_menu m ON m.menu_id = r.menu_id
        WHERE t.dict_type IN ('plan_process', 'witness_point') AND t.status = '0' AND t.del_flag = '0'
          AND m.menu_type = 'C' AND m.status = '0' AND m.perms IN (
              'planManagement:supplierNuclearQualityPlan:list',
              'planManagement:supplierWitnessPlan:list',
              'planManagement:supplierWitnessNotice:list')) <> 6 THEN
        RAISE EXCEPTION '供方三个菜单的六条共用字典引用不完整，整批回滚';
    END IF;
    IF (SELECT md5(coalesce(string_agg(to_jsonb(d)::text, '|' ORDER BY d.dict_code), ''))
        FROM sf_dict_data d JOIN sf_dict_type t USING (dict_id)
        WHERE t.dict_type IN ('plan_process', 'witness_point') AND t.del_flag = '0')
        IS DISTINCT FROM (SELECT shared_items_digest FROM sfjz_supplier_dict_backup_20261123.state) THEN
        RAISE EXCEPTION '厂内共用字典项发生变化，整批回滚';
    END IF;
END $$;
COMMIT;
