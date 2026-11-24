# 业务数据重置升级：20261106（20261109 汇总，20261110 连接账号及目标库修订）

配套文件：`sfjz_business_reset_pg18_20261106.sql`。这是对**既有安装**执行的破坏性业务重置，每次运行都重新清空业务。脚本内已包含 `BEGIN/COMMIT`；任何检查失败均应停止并回滚。

2026-11-24 修订：重置脚本不再依赖迁移状态表；原有目标结构、备份、受保护系统表及事务检查保留。本次代码清理不执行该重置脚本。

## 数据处理范围

| 对象 | 处理方式 |
| --- | --- |
| `qrtz*`、除 `sys_workflow*` 外的 `sys*` 表 | 结构、数据、序列、所有者及授权保持原样 |
| `sys_menu` 的 RCA 页面及按钮 | 只把 `menu_name` 更新为“意见整改单”及相应按钮名称；不改菜单 ID、父子关系、路由、权限、审计字段或角色授权 |
| 共享函数、排序规则 | 保留既有内容，执行前检查兼容性 |
| `sf_dict_type`、`sf_dict_data`、`sf_dict_ref` | 删除重建，导入开发库有效种子；不导入逻辑删除记录，字典项及引用只属于有效字典类型 |
| `sys_workflow_config` | 删除重建，导入有效流程结构，清除环境绑定，停用且未发布 |
| 其余重建表 | 删除重建为空表，包括见证点模板、工区/人员配置、单据、附件引用及流程运行数据 |

流程种子保留节点、表单区块、流转动作、退回规则、会签策略、办理人策略类型等结构；清除管理员、选定的用户/角色/部门/工区、抄送对象、办理人缓存及工区映射。版本为空、运行指纹为空，发布快照表为空。执行后需要线上管理员重新配置、发布并启用流程。

业务字典归属菜单、引用菜单及流程关联菜单按 `perms`、`component` 和菜单类型匹配线上 ID，不要求两套环境 ID 相同。缺失或重复匹配会报错，**不会自动新增菜单或修改角色授权**。种子审计账号/用户 ID 清空，审计时间使用执行时刻。

### 45 张重建表

```text
sf_cnnc_quality_plan_change
sf_component_plan
sf_component_plan_detail
sf_dict_data
sf_dict_ref
sf_dict_type
sf_dispatch_import_log
sf_dispatch_import_log_error
sf_dispatch_plan
sf_dispatch_plan_detail
sf_document_archive_attachment
sf_document_archive_package
sf_document_archive_point
sf_dqt_upload_record
sf_internal_witness_plan
sf_kb_attachment
sf_kb_attachment_access_audit
sf_kb_document
sf_kb_document_revision
sf_kb_document_tag
sf_kb_migration_state
sf_kb_search_daily
sf_monthly_report
sf_monthly_report_staff
sf_nuclear_quality_plan
sf_nuclear_quality_plan_edit_record
sf_quality_monitor_release
sf_rca_report
sf_supervision_agreement
sf_supplier_witness_plan
sf_supplier_witness_plan_log
sf_witness_notice
sf_witness_point_template
sf_work_area_staff
sf_work_area_staff_user
sf_work_contact
sf_work_contact_attachment_receipt
sf_work_contact_dqt_source
sys_workflow_config
sys_workflow_config_snapshot
sys_workflow_instance
sys_workflow_log
sys_workflow_message
sys_workflow_message_recipient
sys_workflow_task
```

### 35 张受保护表

```text
qrtz_blob_triggers
qrtz_calendars
qrtz_cron_triggers
qrtz_fired_triggers
qrtz_job_details
qrtz_locks
qrtz_paused_trigger_grps
qrtz_scheduler_state
qrtz_simple_triggers
qrtz_simprop_triggers
qrtz_triggers
sys_auth_audit
sys_business_notification
sys_dept
sys_dict_data
sys_dict_type
sys_form_code
sys_mail_attempt
sys_mail_scan_cursor
sys_mail_task
sys_mail_template
sys_menu
sys_notification_rule
sys_notification_rule_recipient
sys_notification_sync_job
sys_notification_user_state
sys_role
sys_role_dept
sys_role_menu
sys_table_column_default
sys_table_form_field_default
sys_user
sys_user_page_style_preference
sys_user_role
sys_user_table_column_preference
```

其中 `sys_form_code` 的编号前缀/进度、邮件模板、通知规则、个人偏好也保持线上原样。不要同时运行 `sfjz_rca_display_rename_pg_20261106.sql`：它还会修改编号和其他系统配置，超出本次范围。

## 执行前准备

### 20261109 已汇总的后续升级

用户确认继续沿用清库重置，目标为其他环境部署的旧版本。执行本文件一次即可完成基线重建及以下全部正向升级，无需再依次运行后续 upgrade 文件：

| 来源 | 已合入的结构 |
| --- | --- |
| `sfjz_witness_notice_reissue_pg_20261109.sql` | 见证通知重发链3字段、3索引、版本正数约束、初始化函数与触发器，以及见证通知/厂内计划/供方计划的状态注释 |
| 同一来源文件中的归档附件升级 | `sf_document_archive_attachment.source_storage_name varchar(255) COLLATE "C"` 及有效来源部分唯一索引 |
| `sfjz_work_contact_task_attachment_upgrade.sql` | `sys_workflow_task.attachment_json text NULL DEFAULT NULL` 及个人办理附件注释 |

汇总块位于原最外层 `BEGIN/COMMIT` 内、表结构和原触发器恢复之后、所有者和权限恢复之前。新增函数显式创建在 `public`，避免原 `search_path=pg_catalog,public` 将函数创建到错误 schema。提交前额外核验5字段、4索引、约束及触发器绑定；失败时整份重置回滚。

专项 rollback 和 verify 文件保留用于独立升级场景，不作为重置脚本的一部分，不能与本文件一起批量执行。重置提交后仍须从完整备份恢复业务数据，不能用专项 rollback 恢复清空的45张表。

### 准备步骤

1. 核实应用版本、数据库地址、端口和库名。目标由数据库工具当前连接选择，脚本不限定数据库名称，也不创建或切换数据库。所选库仍必须是 PostgreSQL 18+、UTF8、既有已校验安装，不能在空库或 MySQL 上运行。迁移标记中的 `source_database='sfjzcms_dev'` 是原迁移来源记录，不是目标库名限制。
2. 停止全部应用写入、后台导入、Quartz 消费和邮件发送进程，保持停写直到核验结束。脚本本身不会停止任何进程，也不会清理既有 Quartz 作业。
3. 使用工具当前直接登录的数据库超级用户（例如 `postgres`），无需额外创建 `sfjzcms_app` 或其他应用角色。脚本不创建/重置登录账号或密码。重建表恢复各自原有所有者及表/序列授权，包括转授权链；原本不存在的业务表及序列归当前执行账号所有，沿用数据库默认权限，不额外授予固定账号权限。
4. 备份**完整目标数据库**，包含全部 schema、数据、序列、所有者及授权，保存在仓库外受限目录，并确认可在隔离环境恢复。备份不是由此 SQL 自动生成的。
5. 目标库必须具备清单内受保护表及兼容的共享函数、排序规则。新增系统功能应先执行对应的系统升级脚本；本脚本不会补建或覆盖受保护系统表。遇到未列出的表（含新系统表）、外部外键/视图依赖、继承/分区表、业务表列级授权或行级安全策略时，先停止并评审，不能删掉保护检查强行运行。

以下 PowerShell 示例必须先替换地址和备份路径；密码通过交互输入或部署环境已有的安全凭据提供，不能写进脚本或命令历史。

```powershell
$targetHost = '填写已核实的线上数据库地址'
$targetDatabase = '填写在工具中已核实的目标数据库名'
$backupFile = 'D:/restricted-backups/sfjzcms-before-reset-填写唯一时间戳.dump'
$sqlFile = 'D:/liangyu/code/sfjzcms/sql/sfjz_business_reset_pg18_20261106.sql'

# 将 PostgreSQL 18+ 客户端的 bin 加入 PATH，或使用可执行文件完整路径。
psql -X -h $targetHost -p 5432 -U postgres -d $targetDatabase -c "SELECT inet_server_addr(), inet_server_port(), current_database(), current_user, version();"
if ($LASTEXITCODE -ne 0) { throw '目标检查失败，停止执行' }

pg_dump -h $targetHost -p 5432 -U postgres -d $targetDatabase --format=custom --file=$backupFile
if ($LASTEXITCODE -ne 0) { throw '备份失败，禁止重置' }

pg_restore --list $backupFile
if ($LASTEXITCODE -ne 0) { throw '备份目录检查失败，禁止重置' }

# 备份恢复演练及人工核对目标完成后，完整执行一次；不要加 --single-transaction。
psql -X -v ON_ERROR_STOP=1 -h $targetHost -p 5432 -U postgres -d $targetDatabase -f $sqlFile
if ($LASTEXITCODE -ne 0) { throw '重置失败；保持停写，检查报错及事务回滚结果' }
```

也可以在数据库客户端的**同一个连接**上执行整份 SQL。不要拆成多个连接、只选择中间片段、跳过报错语句或在报错后手动 `COMMIT`。失败后显式执行 `ROLLBACK` 或断开该连接，再确认原数据仍在。

若此前遇到“缺少既有应用角色 sfjzcms_app”或“目标库必须是显式连接的 sfjzcms”错误，在该连接先执行 `ROLLBACK;`，再重新打开本次修订后的 SQL，从文件开头完整执行。沿用现有工具连接，不需要重新配置连接账号或匹配固定库名；该账号仍须满足上面的超级用户要求。

## 提交前及执行后核验

脚本在同一事务内完成：目标/依赖检查、互斥锁、已有表锁、保护表摘要、菜单匹配、重建、种子装载、触发器/索引恢复、所有者/授权恢复、序列调整和最终断言。锁等待超过 10 秒会失败；单条语句超时为 10 分钟，不会悄悄跳过表。

种子在业务触发器安装前导入，避免初始化意外写入系统通知。所有保护表的结构、数据、注释、索引、触发器和授权纳入提交前比较；`sys_menu` 只允许目标 RCA 行的 `menu_name` 变化。保护表所属自增序列的配置和运行位置也会比较。脚本输出版本、种子数量及校验摘要后才提交。

成功后保持停写并执行：

```sql
SELECT 'sf_dict_type' AS object_name, count(*) FROM public.sf_dict_type
UNION ALL SELECT 'sf_dict_data', count(*) FROM public.sf_dict_data
UNION ALL SELECT 'sf_dict_ref', count(*) FROM public.sf_dict_ref
UNION ALL SELECT 'sys_workflow_config', count(*) FROM public.sys_workflow_config;

SELECT flow_code, form_key, status, version, manager_user_id
FROM public.sys_workflow_config ORDER BY form_key;

SELECT menu_id, menu_name, perms, component FROM public.sys_menu
WHERE perms LIKE 'planManagement:rca:%' OR component='planManagement/rca/index'
ORDER BY menu_id;

SELECT count(*) FROM public.sys_workflow_instance; -- 0
SELECT count(*) FROM public.sys_workflow_config_snapshot; -- 0
SELECT count(*) FROM public.sf_rca_report; -- 0
SELECT count(*) FROM public.sf_witness_point_template; -- 0
SELECT count(*) FROM public.sf_work_area_staff; -- 0
```

自增 ID **不保证从 1 开始**：重建后下一个 ID 取旧表最大 ID、旧序列已预留位置和种子最大 ID 之后的可用值，防止遗留系统记录引用新业务。重复执行不会倒退序列。这里使用可随事务回滚的 `ALTER SEQUENCE RESTART`，不调用旧序列的 `nextval/setval`。

**历史系统通知和邮件任务会保留，可能指向已清空的业务。** 本脚本不删除或重置这些记录，序列保护只能避免新旧 ID 复用，不能使旧业务链接继续有效。恢复应用时先保持邮件分发暂停/禁用及 Quartz 自动启动关闭，检查历史待发任务和既有作业；没有确认处置方式前不要恢复邮件消费，不能靠重置邮件游标或全量改为待发处理。具体通知/邮件清理若需要，应作为另一次明确授权的变更。

数据库附件引用会清空，但磁盘/对象存储中的实际文件不删除。切勿根据本 SQL 自动清理文件目录。

确认系统用户/部门/角色及授权可用、业务列表为空、字典可读取后，由管理员重新设置流程绑定、发布及启用。全部检查通过后，按维护安排恢复业务写入、调度和邮件消费。

## 回滚与后续版本

- 提交前出错：停止执行并 `ROLLBACK`，断开连接也会回滚未提交事务。本次重建、菜单改名和新序列调整都在事务内。
- 提交后回退：继续停写，保全重置后的状态，使用执行前完整备份在隔离库恢复并核验，再按部署安排切回。不要用旧建表脚本、逆向菜单替换或空表重建代替数据恢复。
- 后续再次清空业务时可运行同一版本；流程重新配置及新业务数据也会再次被清空。
- 本次按用户明确要求在原文件名内汇总后续结构，修订标识为 `20261109`；下方保留6日冻结信息供追溯，现交付文件以汇总修订摘要为准。本流程持续采用重置升级；若以后要保留业务单据，需要另行设计增量迁移。
- 更新版本时对开发库开启 `REPEATABLE READ READ ONLY` 并导出快照；通过同一快照分别提取清单内表的原生 `pg_dump --schema-only --section=pre-data/post-data --no-owner --no-privileges` 及有效种子，重新审查菜单映射、环境绑定清理、依赖摘要和明确表清单。不得直接导出全库覆盖线上，也不得套用旧的空库安装包。
- 维护脚本依赖检查及事务断言，重复执行隔离验证后再交付。本任务不修改应用 API，不执行三个共享库或线上库的重置。

## 20261106 基线冻结与验证记录

- 来源：`47.113.184.171:5432/sfjzcms`，只读一致快照；冻结时间：`2026-11-06T23:24:44.957725+08:00`。
- 原生工具：PostgreSQL / pg_dump 18.6；运行不依赖来源库、Python 或导出工具。
- 种子：字典类型 **14**、字典项 **766**、字典引用 **31**、流程草稿 **7**。其余 **41** 张重建表均为空。
- 种子 SQL SHA-256：`784d71b39f471b105a499e3a35f310f32ef3fc4430cfd4c08da8e4ac814d7ef8`。
- 原生 pre/post DDL SHA-256：`84adce91df176c9a75a62242575cacd7493e189e71a36789653c5107b6ca7513`。
- 20261106 原冻结交付 SQL SHA-256：`efca94b91da47e29c7e8a527b732cbf2ce87b847a759b804a1b093675df9f39a`（历史值；当前文件另见汇总修订摘要）。
- 上述摘要按 UTF-8、无 BOM、LF 换行计算；Git/编辑器转换为 CRLF 后，需先规范化换行再核验摘要。
- 隔离验证：本机 PostgreSQL 18.6，`127.0.0.1:25433/sfjzcms`，使用真实结构和合成用户/部门/角色/授权/业务记录，未复制来源库用户、密码或历史业务。
- 14 组场景通过：首次重置、菜单 ID 整体偏移、连续三次执行、种子稳定性、表所有者/转授权链、序列高水位、业务触发器、生成列；缺失/重复菜单、未知表、共享函数不兼容、外部视图/外键依赖、列级授权、重建后及改名后故障注入、保护表意外写入、并发重置、缺失业务表补建及错误目标库拒绝。
- 补充验证通过：`psql -X -v ON_ERROR_STOP=1` 完整执行最终文件并提交；中文菜单内容及种子数量正确；默认授权清理、序列转授权链、字典引用唯一约束有效；原生 psql 故障退出码为 3，断连后原表 OID、业务记录、序列位置和菜单名完整恢复。
- 未执行线上或任何现有共享库的重置；未启动 Java、前端或邮件/调度服务。
- 隔离 PostgreSQL（PID 33708）已正常关闭，25433 端口已释放，本轮临时测试代码已删除；注释门禁已检查。自动审批以 `blocked by policy` 拒绝递归删除集群目录，因此 `C:/Users/User/.codex/tmp/sfjzcms-business-reset-20261106/` 中的已停止测试集群、夹具及日志保留，不参与部署。

## 20261109 汇总修订摘要与验证

- 20261109 汇总修订 SQL SHA-256（历史值；UTF-8、无 BOM、LF）：`fb5ea829af91bcbfb78dd5f7e8e3e2a5859ad89674c93de94c4895c516e97f5d`。当前文件摘要见下方 20261110 修订记录。
- 6日原始种子、原生 DDL、45张重建表和35张受保护表清单未改；后续结构以事务内汇总块叠加，保留原停写、备份、目标库、依赖、ACL与序列保护检查。
- PostgreSQL 18.6 本地隔离验证7组通过：来源正向语句逐条覆盖与唯一外层事务；完整首次重置；版本链初始化、唯一性及版本正数约束；再次重置清空业务并保留新结构；升级后注入失败回滚；漏建新字段阻断提交；漏建新索引阻断提交。故障后确认原表 OID、业务哨兵记录及受保护表数据恢复。
- 正式回归入口：[sql/tests/verify_business_reset_pg18.py](tests/verify_business_reset_pg18.py)。只接受显式指定的本机隔离集群和匹配的数据目录，拒绝共享库目标。
- 记录：[验证结果](../.trellis/tasks/11-09-business-reset-rollup/verification.json)。本次未执行线上及现有三个共享数据库的重置。
- 隔离实例 PID `40320` 已正常关闭，子进程已退出，端口 `25435` 已释放。自动审批以 `blocked by policy` 拒绝了包含递归删除的清理命令，故 `C:/Users/User/.codex/tmp/sfjzcms-reset-rollup-20261109-e8ay_9nd/` 保留为已停止的测试目录，不参与交付部署。

## 20261110 连接账号及目标库修订与验证

- 按本次要求沿用数据库工具现有连接，移除固定应用角色存在性检查，以及补建表/序列时向该固定角色授权的两处语句。既有对象的所有者、原授权链恢复和事务保护继续保留。
- 目标数据库由工具当前连接选择，移除固定目标库名检查；结果增加 `target_database` 返回实际执行库名。PostgreSQL 版本、编码、迁移标记、结构、共享函数及事务校验保留。隔离数据库测试工具的目标限制继续保留，只约束测试夹具，不约束交付 SQL。
- 不改表结构、种子、清空范围或历史数据策略。执行前失败用 `ROLLBACK`；提交后的恢复仍须使用重置前的完整备份。
- 当前完整 SQL SHA-256（UTF-8、无 BOM、LF）：`0dd3d4ccd080ef8f8a1930e255a0eccd81d38a666477a7b8821929a676cd4c68`。
- 静态回归5项通过：`python -B -m unittest discover -s sql/tests -p test_business_reset_role_defaults.py -v`，覆盖无固定目标库名、固定角色依赖、既有授权恢复、单一事务、前置检查顺序和文档摘要一致性。与修改前版本比对，种子清单、清空范围、授权捕获、结构升级及最终校验块均未改变。
- 本次未连接数据库执行 SQL，未重跑隔离 PostgreSQL 回归，未启动后台进程。上方历史数据库验证结果不代表本次修订已在目标库执行。
