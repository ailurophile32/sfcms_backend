-- 最近一周新增 SQL 的生产库只读核查（2026-11-02 至 2026-11-08）
-- 覆盖23个正向/清理脚本；8个回滚脚本不是上线必执行项，不纳入缺失判断。
-- 不对本周修改的旧初始化脚本作全库差异比较；11/08 sfjzcms_temp 专用补更也不直接套到生产库。
-- PASS只表示本检查项当前满足预期，不证明某文件执行过，更不代表整库或业务验收通过。
-- MISSING：对象缺失；MISSING_OR_DIFFERENT：配置缺失或不符；REVIEW：定义/数据不符待核实；
-- MANUAL：无法从当前状态证明执行历史或适用性；ERROR：检查受权限/结构/数据格式等阻碍。
-- 无自动修复，不输出可自动执行的迁移命令。清理/重置脚本永远不判定为“应补跑”。
-- 使用：在确认的生产库新查询窗口整份运行，保持同一连接与事务，不要单独运行FETCH。
-- psql示例：psql -X -h <主机> -p 5432 -U <只读账号> -d <生产库> -v ON_ERROR_STOP=1 -f 本文件.sql
-- 账号需可读取相关表与目录。row_security=off会让受RLS过滤的查询报错，避免部分行被误判为全量。
-- 不需要CREATE权限，不建临时表/函数，不写业务/系统表。结果由事务内游标输出，最后ROLLBACK释放。
-- 若超时/取消/断连导致未输出两个结果集，结果不完整；同连接先ROLLBACK再重试。
-- 索引/约束定义差异可能来自等价写法或后续升级，REVIEW不等于必须覆盖现有定义。
-- 所有结果以public schema及本次一致性快照为准。执行期间不阻止正常业务写入。

BEGIN TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY;
SET LOCAL search_path = pg_catalog, public;
SET LOCAL lock_timeout = '3s';
SET LOCAL statement_timeout = '120s';
SET LOCAL idle_in_transaction_session_timeout = '60s';
SET LOCAL row_security = off;

SELECT current_database() AS database_name, inet_server_addr() AS server_address,
       inet_server_port() AS server_port, current_user AS audit_user,
       current_setting('server_version') AS server_version,
       current_setting('transaction_read_only') AS read_only, transaction_timestamp() AS audit_time;

DO $audit$
DECLARE
    checks jsonb := $checks$[
  {
    "source": "sfjz_workflow_message_todo_pg_20261102.sql",
    "label": "sys_workflow_message_recipient.handle_status",
    "kind": "column",
    "table": "sys_workflow_message_recipient",
    "name": "handle_status",
    "datatype": "smallint",
    "nullable": false,
    "default": "0",
    "absent": false
  },
  {
    "source": "sfjz_workflow_message_todo_pg_20261102.sql",
    "label": "sys_workflow_message_recipient.handle_time",
    "kind": "column",
    "table": "sys_workflow_message_recipient",
    "name": "handle_time",
    "datatype": "timestamp without time zone",
    "nullable": true,
    "default": null,
    "absent": false
  },
  {
    "source": "sfjz_workflow_message_todo_pg_20261102.sql",
    "label": "sys_workflow_message_recipient.reply_message_id",
    "kind": "column",
    "table": "sys_workflow_message_recipient",
    "name": "reply_message_id",
    "datatype": "bigint",
    "nullable": true,
    "default": null,
    "absent": false
  },
  {
    "source": "sfjz_workflow_message_todo_pg_20261102.sql",
    "label": "idx_wf_message_recipient_handle",
    "kind": "index",
    "table": "sys_workflow_message_recipient",
    "name": "idx_wf_message_recipient_handle",
    "keys": [
      "recipient_user_id",
      "handle_status",
      "notify_time DESC",
      "recipient_id DESC"
    ],
    "unique": false,
    "predicate": "del_flag = '0'",
    "absent": false
  },
  {
    "source": "sfjz_supervision_agreement_contract_package_upgrade_20261103.sql",
    "label": "sf_supervision_agreement.contract_no",
    "kind": "column",
    "table": "sf_supervision_agreement",
    "name": "contract_no",
    "datatype": "character varying(120)",
    "nullable": true,
    "default": null,
    "absent": false
  },
  {
    "source": "sfjz_supervision_agreement_contract_package_upgrade_20261103.sql",
    "label": "sf_supervision_agreement.purchase_package_no",
    "kind": "column",
    "table": "sf_supervision_agreement",
    "name": "purchase_package_no",
    "datatype": "character varying(120)",
    "nullable": true,
    "default": null,
    "absent": false
  },
  {
    "source": "sfjz_supervision_agreement_contact_pg_20261104.sql",
    "label": "sf_supervision_agreement.supervisor_contact",
    "kind": "column",
    "table": "sf_supervision_agreement",
    "name": "supervisor_contact",
    "datatype": "character varying(100)",
    "nullable": true,
    "default": null,
    "absent": false
  },
  {
    "source": "sfjz_witness_notice_batch_upgrade_20261103.sql",
    "label": "sf_internal_witness_plan.batch_id",
    "kind": "column",
    "table": "sf_internal_witness_plan",
    "name": "batch_id",
    "datatype": "character(36)",
    "nullable": true,
    "default": null,
    "absent": false
  },
  {
    "source": "sfjz_witness_notice_batch_upgrade_20261103.sql",
    "label": "sf_witness_notice.batch_id",
    "kind": "column",
    "table": "sf_witness_notice",
    "name": "batch_id",
    "datatype": "character(36)",
    "nullable": true,
    "default": null,
    "absent": false
  },
  {
    "source": "sfjz_witness_notice_batch_upgrade_20261103.sql",
    "label": "idx_iwp_batch_active",
    "kind": "index",
    "table": "sf_internal_witness_plan",
    "name": "idx_iwp_batch_active",
    "keys": [
      "batch_id",
      "del_flag"
    ],
    "unique": false,
    "predicate": "",
    "absent": false
  },
  {
    "source": "sfjz_witness_notice_batch_upgrade_20261103.sql",
    "label": "idx_wn_batch_active",
    "kind": "index",
    "table": "sf_witness_notice",
    "name": "idx_wn_batch_active",
    "keys": [
      "batch_id",
      "del_flag"
    ],
    "unique": false,
    "predicate": "",
    "absent": false
  },
  {
    "source": "sfjz_witness_notice_batch_upgrade_20261103.sql",
    "label": "uk_wn_batch_plan_active",
    "kind": "index",
    "table": "sf_witness_notice",
    "name": "uk_wn_batch_plan_active",
    "keys": [
      "batch_id",
      "internal_plan_id",
      "del_flag"
    ],
    "unique": true,
    "predicate": "",
    "absent": false
  },
  {
    "source": "sfjz_witness_notice_audit_fields_pg_20261104.sql",
    "label": "sf_witness_notice.witness_status",
    "kind": "column",
    "table": "sf_witness_notice",
    "name": "witness_status",
    "datatype": "smallint",
    "nullable": true,
    "default": null,
    "absent": false
  },
  {
    "source": "sfjz_witness_notice_audit_fields_pg_20261104.sql",
    "label": "sf_witness_notice.is_over_point",
    "kind": "column",
    "table": "sf_witness_notice",
    "name": "is_over_point",
    "datatype": "smallint",
    "nullable": false,
    "default": "0",
    "absent": false
  },
  {
    "source": "sfjz_witness_notice_audit_fields_pg_20261104.sql",
    "label": "sf_internal_witness_plan.witness_result",
    "kind": "column",
    "table": "sf_internal_witness_plan",
    "name": "witness_result",
    "datatype": "",
    "nullable": true,
    "default": null,
    "absent": true
  },
  {
    "source": "sfjz_witness_notice_audit_fields_pg_20261104.sql",
    "label": "sf_internal_witness_plan.is_over_point",
    "kind": "column",
    "table": "sf_internal_witness_plan",
    "name": "is_over_point",
    "datatype": "",
    "nullable": true,
    "default": null,
    "absent": true
  },
  {
    "source": "sfjz_witness_notice_audit_fields_pg_20261104.sql",
    "label": "ck_wn_witness_status",
    "kind": "constraint",
    "table": "sf_witness_notice",
    "name": "ck_wn_witness_status",
    "definition": "CHECK ((witness_status = ANY (ARRAY[1, 2])))"
  },
  {
    "source": "sfjz_witness_notice_audit_fields_pg_20261104.sql",
    "label": "ck_wn_is_over_point",
    "kind": "constraint",
    "table": "sf_witness_notice",
    "name": "ck_wn_is_over_point",
    "definition": "CHECK ((is_over_point = ANY (ARRAY[0, 1])))"
  },
  {
    "source": "sfjz_witness_notice_audit_fields_pg_20261104.sql",
    "label": "idx_wn_internal_latest_audit",
    "kind": "index",
    "table": "sf_witness_notice",
    "name": "idx_wn_internal_latest_audit",
    "keys": [
      "internal_plan_id",
      "notice_id DESC"
    ],
    "unique": false,
    "predicate": "del_flag = '0' AND supplier_plan_id IS NULL",
    "absent": false
  },
  {
    "source": "sfjz_witness_notice_audit_fields_pg_20261104.sql",
    "label": "sys_table_column_default旧审核列配置",
    "kind": "query",
    "sql": "SELECT NOT EXISTS (SELECT 1 FROM public.sys_table_column_default WHERE table_name='plan-internal-witness-plan' AND column_key IN ('witnessResult','isOverPoint'))",
    "expected": "不再存在台账旧审核字段配置",
    "failure": "REVIEW"
  },
  {
    "source": "sfjz_witness_notice_audit_fields_pg_20261104.sql",
    "label": "sys_user_table_column_preference旧审核列配置",
    "kind": "query",
    "sql": "SELECT NOT EXISTS (SELECT 1 FROM public.sys_user_table_column_preference WHERE table_name='plan-internal-witness-plan' AND column_key IN ('witnessResult','isOverPoint'))",
    "expected": "不再存在台账旧审核字段配置",
    "failure": "REVIEW"
  },
  {
    "source": "sfjz_plan_import_sync_upgrade_20261106.sql",
    "label": "sf_dispatch_plan.imported_flag",
    "kind": "column",
    "table": "sf_dispatch_plan",
    "name": "imported_flag",
    "datatype": "smallint",
    "nullable": false,
    "default": "0",
    "absent": false
  },
  {
    "source": "sfjz_plan_import_sync_upgrade_20261106.sql",
    "label": "sf_dispatch_plan_imported_flag_check",
    "kind": "constraint",
    "table": "sf_dispatch_plan",
    "name": "sf_dispatch_plan_imported_flag_check",
    "definition": "CHECK ((imported_flag = ANY (ARRAY[0, 1])))"
  },
  {
    "source": "sfjz_plan_import_sync_upgrade_20261106.sql",
    "label": "sf_component_plan.imported_flag",
    "kind": "column",
    "table": "sf_component_plan",
    "name": "imported_flag",
    "datatype": "smallint",
    "nullable": false,
    "default": "0",
    "absent": false
  },
  {
    "source": "sfjz_plan_import_sync_upgrade_20261106.sql",
    "label": "sf_component_plan_imported_flag_check",
    "kind": "constraint",
    "table": "sf_component_plan",
    "name": "sf_component_plan_imported_flag_check",
    "definition": "CHECK ((imported_flag = ANY (ARRAY[0, 1])))"
  },
  {
    "source": "sfjz_plan_import_sync_upgrade_20261106.sql",
    "label": "sf_supervision_agreement.maintenance_status",
    "kind": "column",
    "table": "sf_supervision_agreement",
    "name": "maintenance_status",
    "datatype": "smallint",
    "nullable": false,
    "default": "1",
    "absent": false
  },
  {
    "source": "sfjz_plan_import_sync_upgrade_20261106.sql",
    "label": "sf_supervision_agreement_maintenance_status_check",
    "kind": "constraint",
    "table": "sf_supervision_agreement",
    "name": "sf_supervision_agreement_maintenance_status_check",
    "definition": "CHECK ((maintenance_status = ANY (ARRAY[0, 1])))"
  },
  {
    "source": "sfjz_plan_import_sync_upgrade_20261106.sql",
    "label": "uk_sf_component_plan_month",
    "kind": "index",
    "table": "sf_component_plan",
    "name": "uk_sf_component_plan_month",
    "keys": [],
    "unique": false,
    "predicate": "",
    "absent": true
  },
  {
    "source": "sfjz_plan_import_sync_upgrade_20261106.sql",
    "label": "idx_sf_component_plan_month",
    "kind": "index",
    "table": "sf_component_plan",
    "name": "idx_sf_component_plan_month",
    "keys": [
      "plan_month",
      "del_flag"
    ],
    "unique": false,
    "predicate": "",
    "absent": false
  },
  {
    "source": "sfjz_plan_import_sync_upgrade_20261106.sql",
    "label": "uk_sf_cpd_unique",
    "kind": "index",
    "table": "sf_component_plan_detail",
    "name": "uk_sf_cpd_unique",
    "keys": [
      "plan_id",
      "job_no",
      "ref_drawing_no",
      "component_name",
      "process_name",
      "start_date",
      "work_area",
      "del_flag"
    ],
    "unique": true,
    "predicate": "",
    "absent": false
  },
  {
    "source": "sfjz_plan_import_sync_upgrade_20261106.sql",
    "label": "idx_sdp_import_latest",
    "kind": "index",
    "table": "sf_dispatch_plan",
    "name": "idx_sdp_import_latest",
    "keys": [
      "imported_flag",
      "create_time DESC",
      "plan_id DESC"
    ],
    "unique": false,
    "predicate": "",
    "absent": false
  },
  {
    "source": "sfjz_plan_import_sync_upgrade_20261106.sql",
    "label": "idx_scp_import_latest",
    "kind": "index",
    "table": "sf_component_plan",
    "name": "idx_scp_import_latest",
    "keys": [
      "imported_flag",
      "create_time DESC",
      "plan_id DESC"
    ],
    "unique": false,
    "predicate": "",
    "absent": false
  },
  {
    "source": "sfjz_plan_import_sync_upgrade_20261106.sql",
    "label": "作业计划导入来源回填",
    "kind": "query",
    "sql": "SELECT NOT EXISTS (SELECT 1 FROM public.sf_dispatch_plan p WHERE imported_flag=0 AND EXISTS (SELECT 1 FROM public.sf_dispatch_import_log l WHERE l.plan_id=p.plan_id AND l.import_status='0'))",
    "expected": "不存在成功导入但 imported_flag=0 的作业计划",
    "failure": "REVIEW"
  },
  {
    "source": "sfjz_plan_import_sync_upgrade_20261106.sql",
    "label": "部套件计划导入来源回填",
    "kind": "query",
    "sql": "SELECT NOT EXISTS (SELECT 1 FROM public.sf_component_plan WHERE imported_flag=0 AND nullif(trim(source_file_name),'') IS NOT NULL)",
    "expected": "不存在有来源文件但 imported_flag=0 的部套件计划",
    "failure": "REVIEW"
  },
  {
    "source": "sfjz_plan_import_sync_dictionary_refs_20261106.sql",
    "label": "计划工序字典与部套件菜单关联",
    "kind": "query",
    "sql": "WITH pairs AS (\n SELECT t.dict_id,t.menu_id AS owner_menu_id,m.menu_id\n FROM public.sf_dict_type t CROSS JOIN public.sys_menu m\n WHERE t.dict_type='plan_process' AND t.del_flag='0' AND t.status='0'\n AND m.perms='planManagement:componentPlan:list' AND m.menu_type='C'\n)\nSELECT EXISTS(SELECT 1 FROM pairs) AND NOT EXISTS(\n SELECT 1 FROM pairs p WHERE p.owner_menu_id IS DISTINCT FROM p.menu_id\n AND NOT EXISTS(SELECT 1 FROM public.sf_dict_ref r WHERE r.dict_id=p.dict_id AND r.menu_id=p.menu_id))",
    "expected": "字典和菜单存在，且菜单拥有字典或存在引用；无基础记录不会判为通过",
    "failure": "REVIEW"
  },
  {
    "source": "sfjz_quality_release_owner_policy_pg_20261104.sql",
    "label": "sf_quality_monitor_release.supervision_agreement_id",
    "kind": "column",
    "table": "sf_quality_monitor_release",
    "name": "supervision_agreement_id",
    "datatype": "bigint",
    "nullable": true,
    "default": null,
    "absent": false
  },
  {
    "source": "sfjz_quality_release_owner_policy_pg_20261104.sql",
    "label": "sys_workflow_task.notice_enabled",
    "kind": "column",
    "table": "sys_workflow_task",
    "name": "notice_enabled",
    "datatype": "smallint",
    "nullable": false,
    "default": "1",
    "absent": false
  },
  {
    "source": "sfjz_quality_release_owner_policy_pg_20261104.sql",
    "label": "ck_workflow_task_notice_enabled",
    "kind": "constraint",
    "table": "sys_workflow_task",
    "name": "ck_workflow_task_notice_enabled",
    "definition": "CHECK ((notice_enabled = ANY (ARRAY[0, 1])))"
  },
  {
    "source": "sfjz_quality_release_owner_policy_pg_20261104.sql",
    "label": "idx_qmr_supervision_agreement",
    "kind": "index",
    "table": "sf_quality_monitor_release",
    "name": "idx_qmr_supervision_agreement",
    "keys": [
      "supervision_agreement_id"
    ],
    "unique": false,
    "predicate": "del_flag = '0' AND supervision_agreement_id IS NOT NULL",
    "absent": false
  },
  {
    "source": "sfjz_quality_release_owner_policy_pg_20261104.sql",
    "label": "通知版本函数正文及触发器绑定",
    "kind": "function",
    "name": "public.sfjz_task_notification_version()",
    "body": "\nBEGIN\n  IF TG_OP='INSERT' THEN\n    IF NEW.notify_status=1 THEN\n      INSERT INTO public.sys_notification_user_state(user_id,content_version,attention_version,create_time,update_time)\n      VALUES(NEW.assignee_user_id,1,CASE WHEN NEW.task_status=0 AND NEW.notice_enabled=1 THEN 1 ELSE 0 END,date_trunc('second',statement_timestamp()),date_trunc('second',statement_timestamp()))\n      ON CONFLICT(user_id) DO UPDATE SET content_version=sys_notification_user_state.content_version+1,\n        attention_version=sys_notification_user_state.attention_version+EXCLUDED.attention_version,\n        update_time=date_trunc('second',statement_timestamp());\n    END IF;\n  ELSIF OLD.assignee_user_id IS DISTINCT FROM NEW.assignee_user_id\n     OR OLD.task_status IS DISTINCT FROM NEW.task_status\n     OR OLD.read_status IS DISTINCT FROM NEW.read_status\n     OR OLD.notify_status IS DISTINCT FROM NEW.notify_status\n     OR OLD.notice_enabled IS DISTINCT FROM NEW.notice_enabled\n     OR OLD.deadline_remind_stage IS DISTINCT FROM NEW.deadline_remind_stage THEN\n    INSERT INTO public.sys_notification_user_state(user_id,content_version,attention_version,create_time,update_time)\n    VALUES(OLD.assignee_user_id,1,0,date_trunc('second',statement_timestamp()),date_trunc('second',statement_timestamp()))\n    ON CONFLICT(user_id) DO UPDATE SET content_version=sys_notification_user_state.content_version+1,update_time=date_trunc('second',statement_timestamp());\n    INSERT INTO public.sys_notification_user_state(user_id,content_version,attention_version,create_time,update_time)\n    VALUES(NEW.assignee_user_id,1,\n      CASE WHEN NEW.task_status=0 AND NEW.notify_status=1 AND NEW.notice_enabled=1 AND\n        (OLD.assignee_user_id IS DISTINCT FROM NEW.assignee_user_id OR OLD.notify_status=0 OR OLD.notice_enabled=0 OR NEW.deadline_remind_stage>OLD.deadline_remind_stage)\n      THEN 1 ELSE 0 END,date_trunc('second',statement_timestamp()),date_trunc('second',statement_timestamp()))\n    ON CONFLICT(user_id) DO UPDATE SET content_version=sys_notification_user_state.content_version+1,\n      attention_version=sys_notification_user_state.attention_version+EXCLUDED.attention_version,\n      update_time=date_trunc('second',statement_timestamp());\n  END IF;\n  RETURN NEW;\nEND ",
    "table": "sys_workflow_task"
  },
  {
    "source": "sfjz_page_style_setting_upgrade_pg_20261106.sql",
    "label": "sys_user_page_style_preference.id",
    "kind": "column",
    "table": "sys_user_page_style_preference",
    "name": "id",
    "datatype": "bigint",
    "nullable": false,
    "default": null,
    "absent": false
  },
  {
    "source": "sfjz_page_style_setting_upgrade_pg_20261106.sql",
    "label": "sys_user_page_style_preference.user_id",
    "kind": "column",
    "table": "sys_user_page_style_preference",
    "name": "user_id",
    "datatype": "bigint",
    "nullable": false,
    "default": null,
    "absent": false
  },
  {
    "source": "sfjz_page_style_setting_upgrade_pg_20261106.sql",
    "label": "sys_user_page_style_preference.preset_code",
    "kind": "column",
    "table": "sys_user_page_style_preference",
    "name": "preset_code",
    "datatype": "smallint",
    "nullable": false,
    "default": "0",
    "absent": false
  },
  {
    "source": "sfjz_page_style_setting_upgrade_pg_20261106.sql",
    "label": "sys_user_page_style_preference.zoom_mode",
    "kind": "column",
    "table": "sys_user_page_style_preference",
    "name": "zoom_mode",
    "datatype": "smallint",
    "nullable": false,
    "default": "0",
    "absent": false
  },
  {
    "source": "sfjz_page_style_setting_upgrade_pg_20261106.sql",
    "label": "sys_user_page_style_preference.zoom_scale",
    "kind": "column",
    "table": "sys_user_page_style_preference",
    "name": "zoom_scale",
    "datatype": "smallint",
    "nullable": false,
    "default": "100",
    "absent": false
  },
  {
    "source": "sfjz_page_style_setting_upgrade_pg_20261106.sql",
    "label": "sys_user_page_style_preference.base_font_size",
    "kind": "column",
    "table": "sys_user_page_style_preference",
    "name": "base_font_size",
    "datatype": "smallint",
    "nullable": false,
    "default": "14",
    "absent": false
  },
  {
    "source": "sfjz_page_style_setting_upgrade_pg_20261106.sql",
    "label": "sys_user_page_style_preference.menu_font_size",
    "kind": "column",
    "table": "sys_user_page_style_preference",
    "name": "menu_font_size",
    "datatype": "smallint",
    "nullable": false,
    "default": "14",
    "absent": false
  },
  {
    "source": "sfjz_page_style_setting_upgrade_pg_20261106.sql",
    "label": "sys_user_page_style_preference.menu_item_height",
    "kind": "column",
    "table": "sys_user_page_style_preference",
    "name": "menu_item_height",
    "datatype": "smallint",
    "nullable": false,
    "default": "40",
    "absent": false
  },
  {
    "source": "sfjz_page_style_setting_upgrade_pg_20261106.sql",
    "label": "sys_user_page_style_preference.menu_item_gap",
    "kind": "column",
    "table": "sys_user_page_style_preference",
    "name": "menu_item_gap",
    "datatype": "smallint",
    "nullable": false,
    "default": "4",
    "absent": false
  },
  {
    "source": "sfjz_page_style_setting_upgrade_pg_20261106.sql",
    "label": "sys_user_page_style_preference.sider_width",
    "kind": "column",
    "table": "sys_user_page_style_preference",
    "name": "sider_width",
    "datatype": "smallint",
    "nullable": false,
    "default": "200",
    "absent": false
  },
  {
    "source": "sfjz_page_style_setting_upgrade_pg_20261106.sql",
    "label": "sys_user_page_style_preference.table_font_size",
    "kind": "column",
    "table": "sys_user_page_style_preference",
    "name": "table_font_size",
    "datatype": "smallint",
    "nullable": false,
    "default": "14",
    "absent": false
  },
  {
    "source": "sfjz_page_style_setting_upgrade_pg_20261106.sql",
    "label": "sys_user_page_style_preference.table_head_height",
    "kind": "column",
    "table": "sys_user_page_style_preference",
    "name": "table_head_height",
    "datatype": "smallint",
    "nullable": false,
    "default": "46",
    "absent": false
  },
  {
    "source": "sfjz_page_style_setting_upgrade_pg_20261106.sql",
    "label": "sys_user_page_style_preference.table_row_height",
    "kind": "column",
    "table": "sys_user_page_style_preference",
    "name": "table_row_height",
    "datatype": "smallint",
    "nullable": false,
    "default": "52",
    "absent": false
  },
  {
    "source": "sfjz_page_style_setting_upgrade_pg_20261106.sql",
    "label": "sys_user_page_style_preference.create_by",
    "kind": "column",
    "table": "sys_user_page_style_preference",
    "name": "create_by",
    "datatype": "character varying(64)",
    "nullable": false,
    "default": "''",
    "absent": false,
    "collation": "sfjz_ai_ci"
  },
  {
    "source": "sfjz_page_style_setting_upgrade_pg_20261106.sql",
    "label": "sys_user_page_style_preference.create_user_id",
    "kind": "column",
    "table": "sys_user_page_style_preference",
    "name": "create_user_id",
    "datatype": "bigint",
    "nullable": true,
    "default": null,
    "absent": false
  },
  {
    "source": "sfjz_page_style_setting_upgrade_pg_20261106.sql",
    "label": "sys_user_page_style_preference.create_time",
    "kind": "column",
    "table": "sys_user_page_style_preference",
    "name": "create_time",
    "datatype": "timestamp(0) without time zone",
    "nullable": true,
    "default": "CURRENT_TIMESTAMP",
    "absent": false
  },
  {
    "source": "sfjz_page_style_setting_upgrade_pg_20261106.sql",
    "label": "sys_user_page_style_preference.update_by",
    "kind": "column",
    "table": "sys_user_page_style_preference",
    "name": "update_by",
    "datatype": "character varying(64)",
    "nullable": false,
    "default": "''",
    "absent": false,
    "collation": "sfjz_ai_ci"
  },
  {
    "source": "sfjz_page_style_setting_upgrade_pg_20261106.sql",
    "label": "sys_user_page_style_preference.update_user_id",
    "kind": "column",
    "table": "sys_user_page_style_preference",
    "name": "update_user_id",
    "datatype": "bigint",
    "nullable": true,
    "default": null,
    "absent": false
  },
  {
    "source": "sfjz_page_style_setting_upgrade_pg_20261106.sql",
    "label": "sys_user_page_style_preference.update_time",
    "kind": "column",
    "table": "sys_user_page_style_preference",
    "name": "update_time",
    "datatype": "timestamp(0) without time zone",
    "nullable": true,
    "default": "CURRENT_TIMESTAMP",
    "absent": false
  },
  {
    "source": "sfjz_page_style_setting_upgrade_pg_20261106.sql",
    "label": "sys_user_page_style_preference.remark",
    "kind": "column",
    "table": "sys_user_page_style_preference",
    "name": "remark",
    "datatype": "character varying(500)",
    "nullable": true,
    "default": null,
    "absent": false,
    "collation": "sfjz_ai_ci"
  },
  {
    "source": "sfjz_page_style_setting_upgrade_pg_20261106.sql",
    "label": "sys_user_page_style_preference_pkey",
    "kind": "constraint",
    "table": "sys_user_page_style_preference",
    "name": "sys_user_page_style_preference_pkey",
    "definition": "PRIMARY KEY (id)"
  },
  {
    "source": "sfjz_page_style_setting_upgrade_pg_20261106.sql",
    "label": "uk_user_page_style_preference",
    "kind": "constraint",
    "table": "sys_user_page_style_preference",
    "name": "uk_user_page_style_preference",
    "definition": "UNIQUE (user_id)"
  },
  {
    "source": "sfjz_page_style_setting_upgrade_pg_20261106.sql",
    "label": "ck_upsp_preset_code",
    "kind": "constraint",
    "table": "sys_user_page_style_preference",
    "name": "ck_upsp_preset_code",
    "definition": "CHECK ((preset_code = ANY (ARRAY[0, 1, 2, 3, 4])))"
  },
  {
    "source": "sfjz_page_style_setting_upgrade_pg_20261106.sql",
    "label": "ck_upsp_zoom_mode",
    "kind": "constraint",
    "table": "sys_user_page_style_preference",
    "name": "ck_upsp_zoom_mode",
    "definition": "CHECK ((zoom_mode = ANY (ARRAY[0, 1])))"
  },
  {
    "source": "sfjz_page_style_setting_upgrade_pg_20261106.sql",
    "label": "ck_upsp_zoom_scale",
    "kind": "constraint",
    "table": "sys_user_page_style_preference",
    "name": "ck_upsp_zoom_scale",
    "definition": "CHECK (((zoom_scale >= 65) AND (zoom_scale <= 125)))"
  },
  {
    "source": "sfjz_page_style_setting_upgrade_pg_20261106.sql",
    "label": "ck_upsp_base_font_size",
    "kind": "constraint",
    "table": "sys_user_page_style_preference",
    "name": "ck_upsp_base_font_size",
    "definition": "CHECK (((base_font_size >= 12) AND (base_font_size <= 18)))"
  },
  {
    "source": "sfjz_page_style_setting_upgrade_pg_20261106.sql",
    "label": "ck_upsp_menu_font_size",
    "kind": "constraint",
    "table": "sys_user_page_style_preference",
    "name": "ck_upsp_menu_font_size",
    "definition": "CHECK (((menu_font_size >= 12) AND (menu_font_size <= 18)))"
  },
  {
    "source": "sfjz_page_style_setting_upgrade_pg_20261106.sql",
    "label": "ck_upsp_menu_item_height",
    "kind": "constraint",
    "table": "sys_user_page_style_preference",
    "name": "ck_upsp_menu_item_height",
    "definition": "CHECK (((menu_item_height >= 28) AND (menu_item_height <= 52)))"
  },
  {
    "source": "sfjz_page_style_setting_upgrade_pg_20261106.sql",
    "label": "ck_upsp_menu_item_gap",
    "kind": "constraint",
    "table": "sys_user_page_style_preference",
    "name": "ck_upsp_menu_item_gap",
    "definition": "CHECK (((menu_item_gap >= 0) AND (menu_item_gap <= 12)))"
  },
  {
    "source": "sfjz_page_style_setting_upgrade_pg_20261106.sql",
    "label": "ck_upsp_sider_width",
    "kind": "constraint",
    "table": "sys_user_page_style_preference",
    "name": "ck_upsp_sider_width",
    "definition": "CHECK (((sider_width >= 180) AND (sider_width <= 280)))"
  },
  {
    "source": "sfjz_page_style_setting_upgrade_pg_20261106.sql",
    "label": "ck_upsp_table_font_size",
    "kind": "constraint",
    "table": "sys_user_page_style_preference",
    "name": "ck_upsp_table_font_size",
    "definition": "CHECK (((table_font_size >= 12) AND (table_font_size <= 16)))"
  },
  {
    "source": "sfjz_page_style_setting_upgrade_pg_20261106.sql",
    "label": "ck_upsp_table_head_height",
    "kind": "constraint",
    "table": "sys_user_page_style_preference",
    "name": "ck_upsp_table_head_height",
    "definition": "CHECK (((table_head_height >= 34) AND (table_head_height <= 56)))"
  },
  {
    "source": "sfjz_page_style_setting_upgrade_pg_20261106.sql",
    "label": "ck_upsp_table_row_height",
    "kind": "constraint",
    "table": "sys_user_page_style_preference",
    "name": "ck_upsp_table_row_height",
    "definition": "CHECK (((table_row_height >= 36) AND (table_row_height <= 64)))"
  },
  {
    "source": "sfjz_page_style_setting_upgrade_pg_20261106.sql",
    "label": "页面样式审计触发器 bi",
    "kind": "trigger",
    "table": "sys_user_page_style_preference",
    "name": "trg_audit_sys_user_page_style_preference_bi",
    "args": "1,1,0",
    "tgtype": 7
  },
  {
    "source": "sfjz_page_style_setting_upgrade_pg_20261106.sql",
    "label": "页面样式审计触发器 bu",
    "kind": "trigger",
    "table": "sys_user_page_style_preference",
    "name": "trg_audit_sys_user_page_style_preference_bu",
    "args": "0,0,1",
    "tgtype": 19
  },
  {
    "source": "sfjz_page_style_setting_upgrade_pg_20261106.sql",
    "label": "页面样式主键自增",
    "kind": "query",
    "sql": "SELECT attidentity='d' FROM pg_attribute WHERE attrelid=to_regclass('public.sys_user_page_style_preference') AND attname='id' AND NOT attisdropped",
    "expected": "id 为 GENERATED BY DEFAULT AS IDENTITY",
    "failure": "REVIEW"
  },
  {
    "source": "sfjz_page_style_setting_upgrade_pg_20261106.sql",
    "label": "页面样式菜单权限 view",
    "kind": "query",
    "sql": "SELECT count(*)=1 AND bool_and(coalesce((m.status='0' AND m.menu_type='C'\n AND m.component='system/PageStyleSetting/index' AND m.path='page-style-setting' AND p.path='system' AND p.menu_type='M'\n AND p.del_flag='0'),false))\nFROM public.sys_menu m LEFT JOIN public.sys_menu p ON p.menu_id=m.parent_id\nWHERE m.perms='system:pageStyleSetting:view' AND m.del_flag='0'",
    "expected": "唯一启用菜单，类型、父菜单和页面路由符合升级脚本",
    "failure": "MISSING_OR_DIFFERENT"
  },
  {
    "source": "sfjz_page_style_setting_upgrade_pg_20261106.sql",
    "label": "页面样式菜单权限 edit",
    "kind": "query",
    "sql": "SELECT count(*)=1 AND bool_and(coalesce((m.status='0' AND m.menu_type='F'\n AND p.perms='system:pageStyleSetting:view'\n AND p.del_flag='0'),false))\nFROM public.sys_menu m LEFT JOIN public.sys_menu p ON p.menu_id=m.parent_id\nWHERE m.perms='system:pageStyleSetting:edit' AND m.del_flag='0'",
    "expected": "唯一启用菜单，类型、父菜单和页面路由符合升级脚本",
    "failure": "MISSING_OR_DIFFERENT"
  },
  {
    "source": "sfjz_page_style_setting_upgrade_pg_20261106.sql",
    "label": "页面样式菜单权限 reset",
    "kind": "query",
    "sql": "SELECT count(*)=1 AND bool_and(coalesce((m.status='0' AND m.menu_type='F'\n AND p.perms='system:pageStyleSetting:view'\n AND p.del_flag='0'),false))\nFROM public.sys_menu m LEFT JOIN public.sys_menu p ON p.menu_id=m.parent_id\nWHERE m.perms='system:pageStyleSetting:reset' AND m.del_flag='0'",
    "expected": "唯一启用菜单，类型、父菜单和页面路由符合升级脚本",
    "failure": "MISSING_OR_DIFFERENT"
  },
  {
    "source": "sfjz_remove_ncr_pg_20261106.sql",
    "label": "sf_rca_report.has_ncr",
    "kind": "column",
    "table": "sf_rca_report",
    "name": "has_ncr",
    "datatype": "",
    "nullable": true,
    "default": null,
    "absent": true
  },
  {
    "source": "sfjz_remove_ncr_pg_20261106.sql",
    "label": "sf_rca_report.ncr_no",
    "kind": "column",
    "table": "sf_rca_report",
    "name": "ncr_no",
    "datatype": "",
    "nullable": true,
    "default": null,
    "absent": true
  },
  {
    "source": "sfjz_remove_ncr_pg_20261106.sql",
    "label": "sf_internal_witness_plan.ncr_no",
    "kind": "column",
    "table": "sf_internal_witness_plan",
    "name": "ncr_no",
    "datatype": "",
    "nullable": true,
    "default": null,
    "absent": true
  },
  {
    "source": "sfjz_remove_ncr_pg_20261106.sql",
    "label": "sf_kb_document.ncr_no",
    "kind": "column",
    "table": "sf_kb_document",
    "name": "ncr_no",
    "datatype": "",
    "nullable": true,
    "default": null,
    "absent": true
  },
  {
    "source": "sfjz_remove_ncr_pg_20261106.sql",
    "label": "sf_work_contact.involves_factory_ncr",
    "kind": "column",
    "table": "sf_work_contact",
    "name": "involves_factory_ncr",
    "datatype": "",
    "nullable": true,
    "default": null,
    "absent": true
  },
  {
    "source": "sfjz_remove_ncr_pg_20261106.sql",
    "label": "sf_work_contact.factory_ncr_no",
    "kind": "column",
    "table": "sf_work_contact",
    "name": "factory_ncr_no",
    "datatype": "",
    "nullable": true,
    "default": null,
    "absent": true
  },
  {
    "source": "sfjz_rca_measure_completed_mail_pg_20261105.sql",
    "label": "邮件类型15有效模板",
    "kind": "query",
    "sql": "SELECT count(*)=1 FROM public.sys_mail_template WHERE mail_type=15 AND del_flag='0'",
    "expected": "恰有一条有效模板；保留管理员自定义内容",
    "failure": "MISSING_OR_DIFFERENT"
  },
  {
    "source": "sfjz_rca_remove_cause_review_upgrade_20261102.sql",
    "label": "当前RCA配置不含旧原因审核节点",
    "kind": "query",
    "sql": "SELECT count(*)>0 AND bool_and(coalesce((\n jsonb_typeof(config_json::jsonb->'nodes')='array'\n AND jsonb_typeof(config_json::jsonb->'sections')='array'\n AND (SELECT jsonb_agg(n->>'nodeCode' ORDER BY ord)\n      FROM jsonb_array_elements(config_json::jsonb->'nodes') WITH ORDINALITY AS x(n,ord))\n     = '[\"PROBLEM\",\"ANALYSIS\",\"DUTY_MEASURE\",\"CLOSE_VERIFY\",\"COMPLETED\"]'::jsonb\n AND config_json::jsonb#>>'{nodes,1,submitButtonText}'='提交至责任判定与纠正措施'\n AND NOT jsonb_path_exists(config_json::jsonb, '$.nodes[*] ? (@.nodeCode == \"CAUSE_REVIEW\" || @.rollbackRule.targetNodeCode == \"CAUSE_REVIEW\")')\n AND NOT jsonb_path_exists(config_json::jsonb, '$.sections[*] ? (@.key == \"cause_review\")')),false))\nFROM public.sys_workflow_config WHERE form_key=3 AND del_flag='0'",
    "expected": "有效RCA配置为约定五节点顺序及新版提交文案，无原因审核节点和回退目标；不要求旧实例改版",
    "failure": "REVIEW"
  },
  {
    "source": "sfjz_rca_remove_cause_review_upgrade_20261102.sql",
    "label": "启用RCA配置的对应发布快照",
    "kind": "query",
    "sql": "SELECT EXISTS(SELECT 1 FROM public.sys_workflow_config WHERE form_key=3 AND del_flag='0' AND status='0')\n AND NOT EXISTS(SELECT 1 FROM public.sys_workflow_config c WHERE c.form_key=3 AND c.del_flag='0' AND c.status='0'\n AND NOT EXISTS(SELECT 1 FROM public.sys_workflow_config_snapshot s\n WHERE s.config_id=c.config_id AND trim(s.version)=trim(c.version) AND s.del_flag='0'\n AND s.config_fingerprint=c.config_fingerprint\n AND (SELECT jsonb_agg(n->>'nodeCode' ORDER BY ord)\n      FROM jsonb_array_elements(s.config_snapshot::jsonb->'nodes') WITH ORDINALITY AS x(n,ord))\n     = '[\"PROBLEM\",\"ANALYSIS\",\"DUTY_MEASURE\",\"CLOSE_VERIFY\",\"COMPLETED\"]'::jsonb\n AND jsonb_typeof(s.config_snapshot::jsonb->'sections')='array'\n AND NOT jsonb_path_exists(s.config_snapshot::jsonb, '$.nodes[*] ? (@.rollbackRule.targetNodeCode == \"CAUSE_REVIEW\")')\n AND NOT jsonb_path_exists(s.config_snapshot::jsonb, '$.sections[*] ? (@.key == \"cause_review\")')))",
    "expected": "启用配置有匹配版本和指纹的无原因审核快照；旧实例继续使用旧快照不算漏执行",
    "failure": "REVIEW"
  },
  {
    "source": "sfjz_quality_monitor_release_split_nodes_pg_20261104.sql",
    "label": "质量放行十节点及数值办理策略",
    "kind": "query",
    "sql": "SELECT count(*)>0 AND bool_and(coalesce((\n jsonb_array_length(config_json::jsonb->'nodes')=10\n AND config_json::jsonb#>>'{nodes,3,nodeCode}'='APPROVAL_RELEASE'\n AND config_json::jsonb#>>'{nodes,4,nodeCode}'='APPROVAL_CONFIRM'\n AND config_json::jsonb#>>'{nodes,7,nodeCode}'='MONITOR_APPROVAL_RELEASE'\n AND config_json::jsonb#>>'{nodes,8,nodeCode}'='MONITOR_APPROVAL_CONFIRM'\n AND NOT EXISTS(SELECT 1 FROM jsonb_array_elements(config_json::jsonb->'nodes') n\n WHERE n->>'type' IS NULL OR ((n->>'type') IS DISTINCT FROM '3'\n AND (coalesce(n->>'operatorStrategy','') !~ '^[0-7]$'\n OR jsonb_typeof(n->'operatorStrategy') IS DISTINCT FROM 'number')))),false))\nFROM public.sys_workflow_config WHERE form_key=2 AND del_flag='0'",
    "expected": "有效质量放行配置为十节点，关键节点位置正确，非结束节点使用0至7策略",
    "failure": "REVIEW"
  },
  {
    "source": "sfjz_quality_monitor_release_split_nodes_pg_20261104.sql",
    "label": "质量放行拆分节点的区段配置",
    "kind": "query",
    "sql": "SELECT count(*)>0 AND bool_and(coalesce((\n jsonb_typeof(config_json::jsonb->'sections')='array'\n AND (SELECT count(*) FROM (VALUES ('approval_parallel','审批放行',false),('monitor_approval','审批确认',true),\n              ('monitor_confirmation','监装审批放行',false),('monitor_release_approval','监装审批确认',true))\n AS e(k,n,r) WHERE (SELECT count(*) FROM jsonb_array_elements(config_json::jsonb->'sections') sec\n WHERE sec->>'key'=e.k AND sec->>'name'=e.n AND sec->'required'=to_jsonb(e.r))=1)=4),false))\nFROM public.sys_workflow_config WHERE form_key=2 AND del_flag='0'",
    "expected": "四个拆分区段的名称和required与升级脚本一致；节点数正确也不能代替区段核验",
    "failure": "REVIEW"
  },
  {
    "source": "sfjz_quality_monitor_release_complete_assignees_pg_20261104.sql",
    "label": "质量放行管理员及显式办理人配置",
    "kind": "query",
    "sql": "SELECT count(*)>0 AND bool_and(coalesce((\n EXISTS(SELECT 1 FROM public.sys_user u WHERE u.user_id=c.manager_user_id AND u.del_flag='0' AND u.status='0' AND u.active_flag='Y')\n AND jsonb_array_length(c.config_json::jsonb->'nodes')=10\n AND NOT EXISTS(SELECT 1 FROM jsonb_array_elements(c.config_json::jsonb->'nodes') n\n WHERE n->>'type' IS NULL OR (n->>'type' IS DISTINCT FROM '3' AND (\n coalesce(n->>'operatorStrategy','') !~ '^[0-7]$'\n OR jsonb_typeof(n->'operatorStrategy') IS DISTINCT FROM 'number'\n OR jsonb_typeof(n->'operatorConfigs') IS DISTINCT FROM 'object'\n OR (n->>'operatorStrategy' IN ('1','2','3','4')\n AND jsonb_array_length(coalesce(n->'operatorConfigs'->(n->>'operatorStrategy')->'operatorUserIds','[]'::jsonb))=0\n AND NOT EXISTS(SELECT 1 FROM jsonb_array_elements(coalesce(n->'operatorConfigs'->(n->>'operatorStrategy')->'operatorRules','[]'::jsonb)) r\n WHERE jsonb_array_length(coalesce(r->'staffIds','[]'::jsonb))>0)))))),false))\nFROM public.sys_workflow_config c WHERE form_key=2 AND del_flag='0'",
    "expected": "有效管理员存在，需指定人员的节点已有人员或规则；动态分配及实际办理仍需应用验收",
    "failure": "REVIEW"
  },
  {
    "source": "sfjz_quality_monitor_release_complete_assignees_pg_20261104.sql",
    "label": "执行历史与适用性",
    "kind": "manual",
    "detail": "补齐配置后仍须由应用校验、发布、启用；SQL状态不证明业务人员分配正确。原脚本仅允许sfjzcms/sfjzcms_clean。"
  },
  {
    "source": "sfjz_quality_release_node_rename_pg_20261104.sql",
    "label": "sys_workflow_config.config_json旧名称残留",
    "kind": "query",
    "sql": "SELECT NOT EXISTS(SELECT 1 FROM public.sys_workflow_config WHERE form_key=2 AND nullif(btrim(config_json),'') IS NOT NULL\n AND (jsonb_path_exists(config_json::jsonb, '$.nodes[*] ? (@.name == \"外检执行\" && (@.nodeCode like_regex \"^EXTERNAL_INSPECTION$\" flag \"i\" || @.sectionKeys[*] == \"external_files\"))')\n OR jsonb_path_exists(config_json::jsonb, '$.sections[*] ? (@.key == \"external_files\" && @.name == \"外检执行\")')\n OR config_json::jsonb->>'fromNodeName'='外检执行' OR config_json::jsonb->>'toNodeName'='外检执行'))",
    "expected": "指定JSON名称字段无旧名称；不检查用户正文",
    "failure": "REVIEW"
  },
  {
    "source": "sfjz_quality_release_node_rename_pg_20261104.sql",
    "label": "sys_workflow_config_snapshot.config_snapshot旧名称残留",
    "kind": "query",
    "sql": "SELECT NOT EXISTS(SELECT 1 FROM public.sys_workflow_config_snapshot WHERE form_key=2 AND nullif(btrim(config_snapshot),'') IS NOT NULL\n AND (jsonb_path_exists(config_snapshot::jsonb, '$.nodes[*] ? (@.name == \"外检执行\" && (@.nodeCode like_regex \"^EXTERNAL_INSPECTION$\" flag \"i\" || @.sectionKeys[*] == \"external_files\"))')\n OR jsonb_path_exists(config_snapshot::jsonb, '$.sections[*] ? (@.key == \"external_files\" && @.name == \"外检执行\")')\n OR config_snapshot::jsonb->>'fromNodeName'='外检执行' OR config_snapshot::jsonb->>'toNodeName'='外检执行'))",
    "expected": "指定JSON名称字段无旧名称；不检查用户正文",
    "failure": "REVIEW"
  },
  {
    "source": "sfjz_quality_release_node_rename_pg_20261104.sql",
    "label": "sys_workflow_instance.config_snapshot旧名称残留",
    "kind": "query",
    "sql": "SELECT NOT EXISTS(SELECT 1 FROM public.sys_workflow_instance WHERE form_key=2 AND nullif(btrim(config_snapshot),'') IS NOT NULL\n AND (jsonb_path_exists(config_snapshot::jsonb, '$.nodes[*] ? (@.name == \"外检执行\" && (@.nodeCode like_regex \"^EXTERNAL_INSPECTION$\" flag \"i\" || @.sectionKeys[*] == \"external_files\"))')\n OR jsonb_path_exists(config_snapshot::jsonb, '$.sections[*] ? (@.key == \"external_files\" && @.name == \"外检执行\")')\n OR config_snapshot::jsonb->>'fromNodeName'='外检执行' OR config_snapshot::jsonb->>'toNodeName'='外检执行'))",
    "expected": "指定JSON名称字段无旧名称；不检查用户正文",
    "failure": "REVIEW"
  },
  {
    "source": "sfjz_quality_release_node_rename_pg_20261104.sql",
    "label": "sys_workflow_instance.rollback_context_json旧名称残留",
    "kind": "query",
    "sql": "SELECT NOT EXISTS(SELECT 1 FROM public.sys_workflow_instance WHERE form_key=2 AND nullif(btrim(rollback_context_json),'') IS NOT NULL\n AND (jsonb_path_exists(rollback_context_json::jsonb, '$.nodes[*] ? (@.name == \"外检执行\" && (@.nodeCode like_regex \"^EXTERNAL_INSPECTION$\" flag \"i\" || @.sectionKeys[*] == \"external_files\"))')\n OR jsonb_path_exists(rollback_context_json::jsonb, '$.sections[*] ? (@.key == \"external_files\" && @.name == \"外检执行\")')\n OR rollback_context_json::jsonb->>'fromNodeName'='外检执行' OR rollback_context_json::jsonb->>'toNodeName'='外检执行'))",
    "expected": "指定JSON名称字段无旧名称；不检查用户正文",
    "failure": "REVIEW"
  },
  {
    "source": "sfjz_quality_release_node_rename_pg_20261104.sql",
    "label": "sys_workflow_instance.current_node_name旧名称残留",
    "kind": "query",
    "sql": "SELECT NOT EXISTS(SELECT 1 FROM public.sys_workflow_instance WHERE form_key=2 AND current_node_name='外检执行')",
    "expected": "质量放行指定名称字段不再为外检执行",
    "failure": "REVIEW"
  },
  {
    "source": "sfjz_quality_release_node_rename_pg_20261104.sql",
    "label": "sys_workflow_task.node_name旧名称残留",
    "kind": "query",
    "sql": "SELECT NOT EXISTS(SELECT 1 FROM public.sys_workflow_task WHERE form_key=2 AND node_name='外检执行')",
    "expected": "质量放行指定名称字段不再为外检执行",
    "failure": "REVIEW"
  },
  {
    "source": "sfjz_quality_release_node_rename_pg_20261104.sql",
    "label": "sys_workflow_task.to_node_name旧名称残留",
    "kind": "query",
    "sql": "SELECT NOT EXISTS(SELECT 1 FROM public.sys_workflow_task WHERE form_key=2 AND to_node_name='外检执行')",
    "expected": "质量放行指定名称字段不再为外检执行",
    "failure": "REVIEW"
  },
  {
    "source": "sfjz_quality_release_node_rename_pg_20261104.sql",
    "label": "sys_workflow_log.node_name旧名称残留",
    "kind": "query",
    "sql": "SELECT NOT EXISTS(SELECT 1 FROM public.sys_workflow_log WHERE form_key=2 AND node_name='外检执行')",
    "expected": "质量放行指定名称字段不再为外检执行",
    "failure": "REVIEW"
  },
  {
    "source": "sfjz_quality_release_node_rename_pg_20261104.sql",
    "label": "sys_workflow_log.to_node_name旧名称残留",
    "kind": "query",
    "sql": "SELECT NOT EXISTS(SELECT 1 FROM public.sys_workflow_log WHERE form_key=2 AND to_node_name='外检执行')",
    "expected": "质量放行指定名称字段不再为外检执行",
    "failure": "REVIEW"
  },
  {
    "source": "sfjz_quality_release_node_rename_pg_20261104.sql",
    "label": "sys_workflow_message.node_name旧名称残留",
    "kind": "query",
    "sql": "SELECT NOT EXISTS(SELECT 1 FROM public.sys_workflow_message WHERE form_key=2 AND node_name='外检执行')",
    "expected": "质量放行指定名称字段不再为外检执行",
    "failure": "REVIEW"
  },
  {
    "source": "sfjz_rca_display_rename_pg_20261106.sql",
    "label": "意见整改单取号规则",
    "kind": "query",
    "sql": "SELECT count(*)>0 AND bool_and(coalesce((prefix='YJZGD' AND rule_name='意见整改单编号'\n AND (template LIKE '{PREFIX}%' OR template LIKE 'YJZGD%')),false))\nFROM public.sys_form_code WHERE form_type=3 AND del_flag='0'",
    "expected": "有效规则名称、YJZGD前缀及模板正确；不要求回退或重置流水号",
    "failure": "REVIEW"
  },
  {
    "source": "sfjz_rca_display_rename_pg_20261106.sql",
    "label": "sys_menu.menu_nameRCA旧名称",
    "kind": "query",
    "sql": "SELECT NOT EXISTS(SELECT 1 FROM public.sys_menu WHERE (perms LIKE 'planManagement:rca:%' OR component='planManagement/rca/index') AND menu_name COLLATE \"C\" ~ '(?<![A-Za-z0-9_.])RCA[[:space:]]*报告|(?<![A-Za-z0-9_.])RCA(?![A-Za-z0-9_.-])')",
    "expected": "指定配置字段不存在需转换的RCA旧名称；可保留自定义名称",
    "failure": "REVIEW"
  },
  {
    "source": "sfjz_rca_display_rename_pg_20261106.sql",
    "label": "sys_workflow_config.flow_nameRCA旧名称",
    "kind": "query",
    "sql": "SELECT NOT EXISTS(SELECT 1 FROM public.sys_workflow_config WHERE (form_key=3) AND flow_name COLLATE \"C\" ~ '(?<![A-Za-z0-9_.])RCA[[:space:]]*报告|(?<![A-Za-z0-9_.])RCA(?![A-Za-z0-9_.-])')",
    "expected": "指定配置字段不存在需转换的RCA旧名称；可保留自定义名称",
    "failure": "REVIEW"
  },
  {
    "source": "sfjz_rca_display_rename_pg_20261106.sql",
    "label": "sys_table_column_default.display_nameRCA旧名称",
    "kind": "query",
    "sql": "SELECT NOT EXISTS(SELECT 1 FROM public.sys_table_column_default WHERE ((table_name IN ('plan-rca','overlay-statistics-rca') AND column_key='reportNo') OR (table_name IN ('knowledge-base-documents','knowledge-base-document-archive') AND column_key IN ('rcaNo','rcaStatus'))) AND display_name COLLATE \"C\" ~ '(?<![A-Za-z0-9_.])RCA[[:space:]]*报告|(?<![A-Za-z0-9_.])RCA(?![A-Za-z0-9_.-])')",
    "expected": "指定配置字段不存在需转换的RCA旧名称；可保留自定义名称",
    "failure": "REVIEW"
  },
  {
    "source": "sfjz_rca_display_rename_pg_20261106.sql",
    "label": "sys_notification_rule.rule_nameRCA旧名称",
    "kind": "query",
    "sql": "SELECT NOT EXISTS(SELECT 1 FROM public.sys_notification_rule WHERE (rule_code IN ('RCA_ANALYSIS_FILL_TIMEOUT','RCA_MEASURE_FILL_TIMEOUT')) AND rule_name COLLATE \"C\" ~ '(?<![A-Za-z0-9_.])RCA[[:space:]]*报告|(?<![A-Za-z0-9_.])RCA(?![A-Za-z0-9_.-])')",
    "expected": "指定配置字段不存在需转换的RCA旧名称；可保留自定义名称",
    "failure": "REVIEW"
  },
  {
    "source": "sfjz_rca_display_rename_pg_20261106.sql",
    "label": "知识库意见整改单类型名称",
    "kind": "query",
    "sql": "SELECT count(*)>0 AND bool_and(coalesce((d.dict_label='意见整改单案例'),false)) FROM public.sf_dict_data d\nJOIN public.sf_dict_type t ON d.dict_id=t.dict_id WHERE t.dict_type='knowledge_document_type' AND d.dict_value='0'",
    "expected": "知识库字典值0存在且名称为意见整改单案例",
    "failure": "REVIEW"
  },
  {
    "source": "sfjz_rca_display_rename_pg_20261106.sql",
    "label": "邮件模板RCA旧名称",
    "kind": "query",
    "sql": "SELECT NOT EXISTS(SELECT 1 FROM public.sys_mail_template WHERE mail_type IN (2,14,15)\n AND (subject_template COLLATE \"C\" ~ '(?<![A-Za-z0-9_.])RCA[[:space:]]*报告|(?<![A-Za-z0-9_.])RCA(?![A-Za-z0-9_.-])' OR body_template COLLATE \"C\" ~ '(?<![A-Za-z0-9_.])RCA[[:space:]]*报告|(?<![A-Za-z0-9_.])RCA(?![A-Za-z0-9_.-])'\n OR default_subject COLLATE \"C\" ~ '(?<![A-Za-z0-9_.])RCA[[:space:]]*报告|(?<![A-Za-z0-9_.])RCA(?![A-Za-z0-9_.-])' OR default_body COLLATE \"C\" ~ '(?<![A-Za-z0-9_.])RCA[[:space:]]*报告|(?<![A-Za-z0-9_.])RCA(?![A-Za-z0-9_.-])'))",
    "expected": "模板2/14/15的指定标题正文不含需转换旧名称；不检查历史邮件",
    "failure": "REVIEW"
  },
  {
    "source": "sfjz_plan_process_duplicate_repair_20261103.sql",
    "label": "原修复目标字典身份与最终状态",
    "kind": "query",
    "sql": "SELECT EXISTS(SELECT 1 FROM public.sf_dict_type WHERE dict_id=3 AND dict_type='plan_process' AND del_flag='0' )\n AND EXISTS(SELECT 1 FROM public.sf_dict_data WHERE dict_code=1100 AND dict_id=3 AND dict_value='525' AND dict_label='转子动平衡,超速,油漆' AND status='1' AND del_flag='0')\n AND EXISTS(SELECT 1 FROM public.sf_dict_data WHERE dict_code=1036 AND dict_id=3 AND dict_value='464' AND dict_label='转子动平衡,超速,油漆' AND status='0' AND del_flag='0')",
    "expected": "原库固定ID匹配且旧字典停用、新字典启用；不匹配可能是不适用，不能直接补跑",
    "failure": "REVIEW"
  },
  {
    "source": "sfjz_plan_process_duplicate_repair_20261103.sql",
    "label": "执行历史与适用性",
    "kind": "manual",
    "detail": "原脚本绑定固定ID和当时行数。缺少目标行、库已重建、数据已归档均不能证明漏执行；复核原预检与当前引用后决定。"
  },
  {
    "source": "sfjz_work_area_duplicate_repair_20261103.sql",
    "label": "原修复目标字典身份与最终状态",
    "kind": "query",
    "sql": "SELECT EXISTS(SELECT 1 FROM public.sf_dict_type WHERE dict_id=1 AND dict_type='work_area' AND del_flag='0' AND status='0')\n AND EXISTS(SELECT 1 FROM public.sf_dict_data WHERE dict_code=455 AND dict_id=1 AND dict_value='10' AND dict_label='线圈工区' AND status='1' AND del_flag='0')\n AND EXISTS(SELECT 1 FROM public.sf_dict_data WHERE dict_code=567 AND dict_id=1 AND dict_value='17' AND dict_label='线圈工区' AND status='0' AND del_flag='0')",
    "expected": "原库固定ID匹配且旧字典停用、新字典启用；不匹配可能是不适用，不能直接补跑",
    "failure": "REVIEW"
  },
  {
    "source": "sfjz_work_area_duplicate_repair_20261103.sql",
    "label": "执行历史与适用性",
    "kind": "manual",
    "detail": "原脚本绑定固定ID和当时行数。缺少目标行、库已重建、数据已归档均不能证明漏执行；复核原预检与当前引用后决定。"
  },
  {
    "source": "sfjz_work_area_duplicate_repair_20261103.sql",
    "label": "sf_component_plan_detail旧工区编码引用",
    "kind": "query",
    "sql": "SELECT NOT EXISTS(SELECT 1 FROM public.sf_component_plan_detail WHERE work_area='10')",
    "expected": "原目标库旧工区编码10无引用；有引用需重新核验，禁止按旧固定ID直接修复",
    "failure": "REVIEW"
  },
  {
    "source": "sfjz_work_area_duplicate_repair_20261103.sql",
    "label": "sf_witness_notice旧工区编码引用",
    "kind": "query",
    "sql": "SELECT NOT EXISTS(SELECT 1 FROM public.sf_witness_notice WHERE work_area='10')",
    "expected": "原目标库旧工区编码10无引用；有引用需重新核验，禁止按旧固定ID直接修复",
    "failure": "REVIEW"
  },
  {
    "source": "sfjz_work_area_duplicate_repair_20261103.sql",
    "label": "sf_kb_document旧工区编码引用",
    "kind": "query",
    "sql": "SELECT NOT EXISTS(SELECT 1 FROM public.sf_kb_document WHERE work_area='10')",
    "expected": "原目标库旧工区编码10无引用；有引用需重新核验，禁止按旧固定ID直接修复",
    "failure": "REVIEW"
  },
  {
    "source": "sfjz_work_area_duplicate_repair_20261103.sql",
    "label": "sf_dispatch_plan_detail旧工区编码引用",
    "kind": "query",
    "sql": "SELECT NOT EXISTS(SELECT 1 FROM public.sf_dispatch_plan_detail WHERE work_area='10')",
    "expected": "原目标库旧工区编码10无引用；有引用需重新核验，禁止按旧固定ID直接修复",
    "failure": "REVIEW"
  },
  {
    "source": "sfjz_work_area_duplicate_repair_20261103.sql",
    "label": "sf_internal_witness_plan旧工区编码引用",
    "kind": "query",
    "sql": "SELECT NOT EXISTS(SELECT 1 FROM public.sf_internal_witness_plan WHERE work_area_value='10')",
    "expected": "原目标库旧工区编码10无引用；有引用需重新核验，禁止按旧固定ID直接修复",
    "failure": "REVIEW"
  },
  {
    "source": "sfjz_work_area_duplicate_repair_20261103.sql",
    "label": "sf_witness_point_template旧工区编码引用",
    "kind": "query",
    "sql": "SELECT NOT EXISTS(SELECT 1 FROM public.sf_witness_point_template WHERE work_area_value='10')",
    "expected": "原目标库旧工区编码10无引用；有引用需重新核验，禁止按旧固定ID直接修复",
    "failure": "REVIEW"
  },
  {
    "source": "sfjz_work_area_duplicate_repair_20261103.sql",
    "label": "sf_work_area_staff旧工区编码引用",
    "kind": "query",
    "sql": "SELECT NOT EXISTS(SELECT 1 FROM public.sf_work_area_staff WHERE work_area='10')",
    "expected": "原目标库旧工区编码10无引用；有引用需重新核验，禁止按旧固定ID直接修复",
    "failure": "REVIEW"
  },
  {
    "source": "sfjz_plan_process_duplicate_repair_20261103.sql",
    "label": "sf_component_plan_detail重复工序引用",
    "kind": "query",
    "sql": "SELECT NOT EXISTS(SELECT 1 FROM public.sf_component_plan_detail WHERE process_value='525')",
    "expected": "重复工序无新业务引用；不改写早于该字典项的历史见证模板",
    "failure": "REVIEW"
  },
  {
    "source": "sfjz_plan_process_duplicate_repair_20261103.sql",
    "label": "sf_dispatch_plan_detail重复工序引用",
    "kind": "query",
    "sql": "SELECT NOT EXISTS(SELECT 1 FROM public.sf_dispatch_plan_detail WHERE process_value='525')",
    "expected": "重复工序无新业务引用；不改写早于该字典项的历史见证模板",
    "failure": "REVIEW"
  },
  {
    "source": "sfjz_plan_process_duplicate_repair_20261103.sql",
    "label": "sf_internal_witness_plan重复工序引用",
    "kind": "query",
    "sql": "SELECT NOT EXISTS(SELECT 1 FROM public.sf_internal_witness_plan WHERE plan_process_value='525')",
    "expected": "重复工序无新业务引用；不改写早于该字典项的历史见证模板",
    "failure": "REVIEW"
  },
  {
    "source": "sfjz_plan_process_duplicate_repair_20261103.sql",
    "label": "sf_rca_report重复工序引用",
    "kind": "query",
    "sql": "SELECT NOT EXISTS(SELECT 1 FROM public.sf_rca_report WHERE process_dict_id=1100)",
    "expected": "重复工序无新业务引用；不改写早于该字典项的历史见证模板",
    "failure": "REVIEW"
  },
  {
    "source": "sfjz_witness_notice_remove_coordinator_pg_20261105.sql",
    "label": "customer_attend_json旧经办人键",
    "kind": "query",
    "sql": "SELECT NOT EXISTS(SELECT 1 FROM public.sf_witness_notice WHERE jsonb_typeof(customer_attend_json)='object' AND customer_attend_json ? 'coordinator')",
    "expected": "该出席JSON不含coordinator；存在也可能是执行后重新写入",
    "failure": "REVIEW"
  },
  {
    "source": "sfjz_witness_notice_remove_coordinator_pg_20261105.sql",
    "label": "internal_attend_json旧经办人键",
    "kind": "query",
    "sql": "SELECT NOT EXISTS(SELECT 1 FROM public.sf_witness_notice WHERE jsonb_typeof(internal_attend_json)='object' AND internal_attend_json ? 'coordinator')",
    "expected": "该出席JSON不含coordinator；存在也可能是执行后重新写入",
    "failure": "REVIEW"
  },
  {
    "source": "sfjz_rca_legacy_stage_cleanup_20261103.sql",
    "label": "执行历史与适用性",
    "kind": "manual",
    "detail": "逻辑删除历史RCA。现有stage=5或旧实例可能是待保留业务；空结果也不能证明清理脚本已执行。须核对执行记录及业务处置决定。"
  },
  {
    "source": "sfjz_rca_merge_duty_measure_cleanup_20261105.sql",
    "label": "执行历史与适用性",
    "kind": "manual",
    "detail": "会物理删除全部RCA及关联数据。生产有数据是正常情况，不能据此判定漏执行；禁止自动补跑。"
  },
  {
    "source": "sfjz_witness_notice_date_range_cleanup_pg_20261105.sql",
    "label": "执行历史与适用性",
    "kind": "manual",
    "detail": "会物理删除全部见证通知及关联流程。新通知存在不代表漏执行；禁止自动补跑。"
  },
  {
    "source": "sfjz_business_reset_pg18_20261106.sql",
    "label": "执行历史与适用性",
    "kind": "manual",
    "detail": "重建45张业务表。只能用发布/运维执行记录确认是否执行及是否应执行，不能通过当前行数判断；禁止自动补跑。"
  }
]$checks$::jsonb;
    item jsonb;
    report jsonb := '[]'::jsonb;
    actual jsonb;
    expected jsonb;
    result_status text;
    detail text;
    target oid;
    matched boolean;
    expected_text text;
    actual_text text;
    err_state text;
    err_message text;
    sequence_no integer := 0;
    summary_cursor refcursor := 'sfjz_sql_audit_summary';
    detail_cursor refcursor := 'sfjz_sql_audit_detail';
BEGIN
    FOR item IN SELECT value FROM jsonb_array_elements(checks) LOOP
        sequence_no := sequence_no + 1;
        actual := NULL;
        expected := item - 'sql' - 'body';
        result_status := 'PASS';
        detail := '本项当前满足预期；不证明原SQL已执行。';
        BEGIN
            CASE item->>'kind'
            WHEN 'manual' THEN
                result_status := 'MANUAL';
                detail := item->>'detail';
            WHEN 'column' THEN
                target := to_regclass(format('public.%I', item->>'table'));
                IF target IS NULL THEN
                    result_status := 'MISSING'; detail := '基础表不存在，不能将缺列/删列判为通过。';
                ELSE
                    SELECT jsonb_build_object('type',format_type(a.atttypid,a.atttypmod),
                        'nullable',NOT a.attnotnull,'default',pg_get_expr(d.adbin,d.adrelid),
                        'collation',coll.collname) INTO actual
                    FROM pg_attribute a LEFT JOIN pg_attrdef d ON d.adrelid=a.attrelid AND d.adnum=a.attnum
                    LEFT JOIN pg_collation coll ON coll.oid=a.attcollation
                    WHERE a.attrelid=target AND a.attname=item->>'name' AND a.attnum>0 AND NOT a.attisdropped;
                    IF (item->>'absent')::boolean THEN
                        IF actual IS NOT NULL THEN result_status := 'REVIEW'; detail := '按新版应移除的列仍存在；确认部署与数据备份后再决定。'; END IF;
                    ELSIF actual IS NULL THEN
                        result_status := 'MISSING'; detail := '预期列不存在。';
                    ELSE
                        actual_text := regexp_replace(coalesce(actual->>'default','NULL'), '::[a-z ]+(\([0-9, ]+\))?', '', 'g');
                        actual_text := regexp_replace(lower(actual_text), '[[:space:]()'']', '', 'g');
                        expected_text := regexp_replace(lower(coalesce(item->>'default','NULL')), '[[:space:]()'']', '', 'g');
                        IF actual->>'type' IS DISTINCT FROM item->>'datatype'
                            OR actual->'nullable' IS DISTINCT FROM item->'nullable'
                            OR actual_text IS DISTINCT FROM expected_text
                            OR (item ? 'collation' AND actual->>'collation' IS DISTINCT FROM item->>'collation') THEN
                            result_status := 'REVIEW'; detail := '列已存在，但类型、可空性、默认值或指定排序规则与本次SQL不同。';
                        END IF;
                    END IF;
                END IF;
            WHEN 'index' THEN
                target := to_regclass(format('public.%I',item->>'table'));
                SELECT jsonb_build_object('table',t.relname,'unique',i.indisunique,
                    'valid',i.indisvalid,'ready',i.indisready,'method',am.amname,
                    'keys',(SELECT jsonb_agg(pg_get_indexdef(i.indexrelid,k,true)
                        || CASE WHEN (i.indoption[k-1] & 1)=1 THEN ' DESC' ELSE '' END
                        || CASE WHEN (i.indoption[k-1] & 3)=2 THEN ' NULLS FIRST'
                                WHEN (i.indoption[k-1] & 3)=1 THEN ' NULLS LAST' ELSE '' END ORDER BY k)
                        FROM generate_series(1,i.indnkeyatts) k),
                    'include_count',i.indnatts-i.indnkeyatts,
                    'predicate',coalesce(pg_get_expr(i.indpred,i.indrelid),''),
                    'definition',pg_get_indexdef(i.indexrelid)) INTO actual
                FROM pg_index i JOIN pg_class c ON c.oid=i.indexrelid
                JOIN pg_namespace n ON n.oid=c.relnamespace JOIN pg_class t ON t.oid=i.indrelid
                JOIN pg_am am ON am.oid=c.relam
                WHERE n.nspname='public' AND c.relname=item->>'name';
                IF target IS NULL THEN
                    result_status := 'MISSING'; detail := '基础表不存在。';
                ELSIF (item->>'absent')::boolean THEN
                    IF actual IS NOT NULL THEN result_status := 'REVIEW'; detail := '新版应移除的旧索引仍存在。'; END IF;
                ELSIF actual IS NULL THEN
                    result_status := 'MISSING'; detail := '预期命名索引不存在；也应核对是否有等价的其他名称索引。';
                ELSE
                    actual_text := regexp_replace(lower(actual->>'predicate'), '::(text|bpchar|character varying)', '', 'g');
                    actual_text := regexp_replace(actual_text, '[[:space:]()]', '', 'g');
                    expected_text := regexp_replace(lower(item->>'predicate'), '[[:space:]()]', '', 'g');
                    IF actual->>'table' IS DISTINCT FROM item->>'table'
                        OR actual->'unique' IS DISTINCT FROM item->'unique'
                        OR actual->'keys' IS DISTINCT FROM item->'keys'
                        OR actual->>'valid'<>'true' OR actual->>'ready'<>'true'
                        OR actual->>'method'<>'btree' OR actual->>'include_count'<>'0'
                        OR actual_text IS DISTINCT FROM expected_text THEN
                        result_status := 'REVIEW'; detail := '索引存在，但列顺序、唯一性、过滤条件或有效状态不同。';
                    END IF;
                END IF;
            WHEN 'constraint' THEN
                SELECT jsonb_build_object('definition',pg_get_constraintdef(c.oid,true),
                    'validated',c.convalidated) INTO actual FROM pg_constraint c
                WHERE c.conrelid=to_regclass(format('public.%I',item->>'table')) AND c.conname=item->>'name';
                IF actual IS NULL THEN
                    result_status := 'MISSING'; detail := '预期命名约束不存在；自动命名可能不同，补更前核对等价约束。';
                ELSE
                    actual_text := regexp_replace(lower(actual->>'definition'),'[[:space:]()]','','g');
                    expected_text := regexp_replace(lower(item->>'definition'),'[[:space:]()]','','g');
                    IF actual_text IS DISTINCT FROM expected_text OR actual->>'validated'<>'true' THEN
                        result_status := 'REVIEW'; detail := '约束存在，但定义不同或尚未验证。';
                    END IF;
                END IF;
            WHEN 'trigger' THEN
                -- 触发器参数存于tgargs并由TG_ARGV读取；触发器函数本身仍是零SQL参数签名。
                SELECT jsonb_build_object('type',t.tgtype,'enabled',t.tgenabled,
                    'function',t.tgfoid::regproc::text,'args',replace(encode(t.tgargs,'escape'),E'\\000',','),
                    'expected_function',t.tgfoid=to_regprocedure('public.sfjz_audit_stamp()')) INTO actual
                FROM pg_trigger t WHERE t.tgrelid=to_regclass(format('public.%I',item->>'table'))
                    AND t.tgname=item->>'name' AND NOT t.tgisinternal;
                IF actual IS NULL THEN result_status := 'MISSING'; detail := '预期审计触发器不存在。';
                ELSIF actual->>'type' IS DISTINCT FROM item->>'tgtype'
                    OR actual->>'enabled' NOT IN ('O','A') OR actual->>'expected_function'<>'true'
                    OR trim(trailing ',' FROM actual->>'args') IS DISTINCT FROM item->>'args' THEN
                    result_status := 'REVIEW'; detail := '审计触发器事件、参数、函数或启用状态不同。';
                END IF;
            WHEN 'function' THEN
                SELECT jsonb_build_object('body',p.prosrc,'language',l.lanname,
                    'return_type',p.prorettype::regtype::text,
                    'bound',EXISTS(SELECT 1 FROM pg_trigger t WHERE t.tgrelid=to_regclass(format('public.%I',item->>'table'))
                        AND t.tgfoid=p.oid AND NOT t.tgisinternal AND t.tgenabled IN ('O','A'))) INTO actual
                FROM pg_proc p JOIN pg_language l ON l.oid=p.prolang
                WHERE p.oid=to_regprocedure(item->>'name');
                IF actual IS NULL THEN result_status := 'MISSING'; detail := '预期函数不存在。';
                ELSE
                    matched := regexp_replace(actual->>'body','[[:space:]]','','g')=
                        regexp_replace(item->>'body','[[:space:]]','','g');
                    actual := (actual-'body') || jsonb_build_object('body_matches_source',matched);
                    IF NOT matched OR actual->>'bound'<>'true' OR actual->>'language'<>'plpgsql'
                        OR actual->>'return_type'<>'trigger' THEN
                        result_status := 'REVIEW'; detail := '函数正文与本次升级不同或未绑定有效触发器；后续合法升级也可能造成差异。';
                    END IF;
                END IF;
            WHEN 'query' THEN
                -- 查询均为本文件固定SELECT；单项异常不会将其他项误判为通过。
                matched := NULL;
                EXECUTE item->>'sql' INTO matched;
                actual := jsonb_build_object('matches',matched);
                IF matched IS DISTINCT FROM true THEN
                    result_status := item->>'failure';
                    detail := '当前状态不满足预期或缺少基础记录；可能漏更、已回滚或存在后续变更，不能直接补跑。';
                END IF;
            ELSE
                RAISE EXCEPTION '未知检查类型: %',item->>'kind';
            END CASE;
        EXCEPTION WHEN OTHERS THEN
            GET STACKED DIAGNOSTICS err_state=RETURNED_SQLSTATE,err_message=MESSAGE_TEXT;
            result_status := 'ERROR';
            detail := '本项无法完成：' || err_state || ' ' || err_message;
        END;
        report := report || jsonb_build_array(jsonb_build_object(
            'seq',sequence_no,'source_sql',item->>'source','check_item',item->>'label',
            'status',result_status,'expected',expected,'actual',actual,'detail',detail));
    END LOOP;

    OPEN summary_cursor FOR
    SELECT current_database() AS database_name, source_sql,
        CASE WHEN bool_or(status='ERROR') THEN 'ERROR'
             WHEN bool_or(status IN ('MISSING','MISSING_OR_DIFFERENT')) THEN 'MISSING_OR_DIFFERENT'
             WHEN bool_or(status='REVIEW') THEN 'REVIEW'
             WHEN bool_or(status='MANUAL') THEN 'MANUAL' ELSE 'PASS' END AS status,
        count(*) AS checks, count(*) FILTER(WHERE status='PASS') AS passed,
        count(*) FILTER(WHERE status IN ('MISSING','MISSING_OR_DIFFERENT')) AS missing_or_different,
        count(*) FILTER(WHERE status='REVIEW') AS review,
        count(*) FILTER(WHERE status='ERROR') AS errors,
        count(*) FILTER(WHERE status='MANUAL') AS manual,
        '仅核对检查点当前状态；不是执行日志，不是自动补跑清单'::text AS interpretation
    FROM jsonb_to_recordset(report) AS r(source_sql text,status text)
    GROUP BY source_sql ORDER BY source_sql;

    OPEN detail_cursor FOR
    SELECT current_database() AS database_name, *
    FROM jsonb_to_recordset(report) AS r(seq integer,source_sql text,check_item text,status text,
        expected jsonb,actual jsonb,detail text)
    ORDER BY CASE status WHEN 'ERROR' THEN 0 WHEN 'MISSING' THEN 1 WHEN 'MISSING_OR_DIFFERENT' THEN 2
             WHEN 'REVIEW' THEN 3 WHEN 'MANUAL' THEN 4 ELSE 5 END,source_sql,seq;
END;
$audit$;

-- 结果一：按原SQL汇总；结果二：具体缺失对象、定义差异或无法判断原因。
FETCH ALL FROM sfjz_sql_audit_summary;
FETCH ALL FROM sfjz_sql_audit_detail;
ROLLBACK;
