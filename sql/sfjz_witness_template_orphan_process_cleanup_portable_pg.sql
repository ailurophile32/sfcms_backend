-- PostgreSQL跨环境清理：先连接需要处理的库；本脚本已包含目标库、清理前后数量核验与逐批备份。
-- 正常部署只需通用安装SQL及本文件；独立verify/rollback脚本仅供额外核对或恢复时使用。
-- 只逻辑删除“工序value找不到未删除plan_process字典项”的有效见证点模板。
-- 停用但仍存在的类型/字典项保留；不修改字典、标准工序模板、原value或任何其他业务字段。
-- 每次执行按批次备份完整原记录；重复执行只清理当时仍有效的异常记录。
SELECT current_database() AS target_database,inet_server_addr() AS server_address,current_user AS database_operator;
SELECT count(*) AS candidates_before_cleanup FROM public.sf_witness_point_template w
WHERE w.del_flag='0' AND NOT EXISTS(
    SELECT 1 FROM public.sf_dict_data d JOIN public.sf_dict_type t ON t.dict_id=d.dict_id
    WHERE t.dict_type='plan_process' AND t.del_flag='0' AND d.del_flag='0'
      AND d.dict_value=w.plan_process_value);

BEGIN;
SET LOCAL lock_timeout='5s';
SET LOCAL statement_timeout='60s';
-- 先阻止字典维护取得类型行锁，再冻结字典引用与模板，避免清理期间并发修复。
LOCK TABLE public.sf_dict_type IN EXCLUSIVE MODE;
LOCK TABLE public.sf_dict_data IN SHARE MODE;
LOCK TABLE public.sf_witness_point_template IN SHARE ROW EXCLUSIVE MODE;

DO $$ BEGIN
    IF (SELECT count(*) FROM public.sf_dict_type WHERE dict_type='plan_process' AND del_flag='0')<>1 THEN
        RAISE EXCEPTION 'plan_process有效字典类型缺失或不唯一，可能未完成迁移，禁止清理';
    END IF;
    IF NOT EXISTS(SELECT 1 FROM public.sf_dict_data d JOIN public.sf_dict_type t ON t.dict_id=d.dict_id
        WHERE t.dict_type='plan_process' AND t.del_flag='0' AND d.del_flag='0') THEN
        RAISE EXCEPTION '工序字典未删除项为空，可能未完成迁移，禁止清理';
    END IF;
END $$;

-- 独立恢复资产；不复用业务表，不依赖扩展或固定库名、菜单ID、字典ID。
CREATE TABLE IF NOT EXISTS public.sf_witness_template_orphan_process_backup (
    cleanup_batch varchar(64) NOT NULL,
    template_id bigint NOT NULL,
    row_data jsonb NOT NULL,
    audit_marker varchar(64) NOT NULL,
    cleaned_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    executed_by text NOT NULL DEFAULT current_user,
    restored_at timestamptz,
    PRIMARY KEY(cleanup_batch,template_id)
);
COMMENT ON TABLE public.sf_witness_template_orphan_process_backup
    IS '缺失工序字典引用的见证点模板清理备份；按批次保存完整原记录供人工回滚';
CREATE TEMP TABLE sf_wpt_cleanup_current_batch ON COMMIT DROP AS
SELECT to_char(clock_timestamp(),'YYYYMMDD_HH24MISS')||'_'||substr(md5(random()::text),1,12) AS batch;

INSERT INTO public.sf_witness_template_orphan_process_backup(cleanup_batch,template_id,row_data,audit_marker)
SELECT b.batch,w.template_id,to_jsonb(w),'sql-orphan-cleanup:'||b.batch
FROM public.sf_witness_point_template w CROSS JOIN sf_wpt_cleanup_current_batch b
WHERE w.del_flag='0' AND NOT EXISTS(
    SELECT 1 FROM public.sf_dict_data d JOIN public.sf_dict_type t ON t.dict_id=d.dict_id
    WHERE t.dict_type='plan_process' AND t.del_flag='0' AND d.del_flag='0'
      AND d.dict_value=w.plan_process_value);

DO $$
DECLARE expected_count bigint; changed_count bigint;
BEGIN
    SELECT count(*) INTO expected_count FROM public.sf_witness_template_orphan_process_backup b
        JOIN sf_wpt_cleanup_current_batch c ON c.batch=b.cleanup_batch;
    UPDATE public.sf_witness_point_template w
    SET del_flag=w.template_id::varchar,update_by=b.audit_marker,update_user_id=NULL,update_time=current_timestamp
    FROM public.sf_witness_template_orphan_process_backup b JOIN sf_wpt_cleanup_current_batch c ON c.batch=b.cleanup_batch
    WHERE w.template_id=b.template_id AND w.del_flag='0';
    GET DIAGNOSTICS changed_count=ROW_COUNT;
    IF changed_count<>expected_count THEN RAISE EXCEPTION '清理数量与备份数量不一致，整批回滚'; END IF;
END $$;

-- 记下cleanup_batch，恢复时填入rollback脚本。这个结果在同一事务中生成，COMMIT成功才算执行完成。
SELECT c.batch AS cleanup_batch,count(b.template_id) AS logically_deleted_templates
FROM sf_wpt_cleanup_current_batch c LEFT JOIN public.sf_witness_template_orphan_process_backup b ON b.cleanup_batch=c.batch
GROUP BY c.batch;
COMMIT;

-- 应为0；如执行后又并发新增了异常记录，按新候选核对后可再次执行，不恢复已删除记录。
SELECT count(*) AS remaining_orphans FROM public.sf_witness_point_template w
WHERE w.del_flag='0' AND NOT EXISTS(
    SELECT 1 FROM public.sf_dict_data d JOIN public.sf_dict_type t ON t.dict_id=d.dict_id
    WHERE t.dict_type='plan_process' AND t.del_flag='0' AND d.del_flag='0'
      AND d.dict_value=w.plan_process_value);
