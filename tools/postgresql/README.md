# PostgreSQL 迁移操作

2026-11-24 修订：已移除应用数据库启动门禁和迁移状态表依赖。下述历史迁移结果仍用于追溯，核验结果由工具输出的本地报告承担。

本目录是 `pssql` 分支的正式迁移工具，适用于 Python 3.13 / Java 21。
正式目标已装载并封存：79 表、9,855 行、1,324 列、281 索引、61 序列、133 用户触发器。全部源列内容零差异。建库、数据核验、隔离 API 验证与新服务器上线是不同的检查点。
详细功能矩阵和回退要求见前端仓库原实施方案
`D:/liangyu/code/sfjzcms_ui/docs/2026-10-27-MySQL迁移PostgreSQL实施方案.md`。

## 已确认范围

- 唯一源：MySQL `47.113.184.171:3306/sfjzcms_dev`。
- 正式目标：PostgreSQL `47.113.184.171:5432/sfjzcms`；演练用 `sfjzcms_test`。
- 用户已明确允许直接连接、无需 TLS；默认 `sslmode=disable`。
- 用户要求清理不参与运行的备份表：2026-10-27 已在源开发库和演练库各删除 27 表；清理前完整快照及删除清单保留在 Git 外的受限目录。
- 当前源有 79 表、1,323 列、280 索引、100 触发器、6 例程；自动更新时间列为 11 个。全部业务历史、软删、流程快照、日志、附件引用、队列及 Quartz 都保留。用户已明确排除旧附件文件实体；不复制旧文件，不清空或重写数据库引用。新服务器通过 SFJ_DATA_DIR 指定新的文件目录。
- `inventory.py` 中的 27 表不再迁移；旧快照用于灾备恢复，不能用于常规建库。
- 切分支不会搬数据、更新运行中的 jar 或同步两库。用户确认后续在另一服务器独立部署，源系统继续运行；以一致快照初始化目标，不做持续同步，无需停止原后端。

## 凭据与依赖

```powershell
python -m pip install -r tools/postgresql/requirements.txt
# 在当前进程中设置 SFJ_PG_ADMIN_PASSWORD；不要写入仓库文件或日志。
# 可选 SFJ_PG_ADMIN_USERNAME，默认 postgres。
```

工具从未改动的本地 `master` 的 `application-dev.yml` 读取 MySQL 开发库凭据，
核对主机、端口和库名后才连接。管理员密码仅由进程环境读取，不接受命令行密码参数。
快照包含真实业务数据，必须写到仓库外、受限 ACL 且有备份的目录；不要提交 Git。

`configure-local` 创建非超级用户 `sfjzcms_app`，随机密码仅保存于当前 Java 用户的
`${user.home}/.sfjzcms/pssql.yml`。该账号只有指定库的表 CRUD、序列和例程权限，
不能建库、建角色或修改业务表结构。每个部署用户都需要自己的外置文件或
`SFJ_PG_USERNAME` / `SFJ_PG_PASSWORD` 环境配置。现有角色缺少对应本地凭据时工具拒绝重置密码。
外置文件目录也应只允许部署用户和 SYSTEM 访问。

## 标准顺序

下例中的 `$snapshotPath` 必须是新的仓库外绝对路径；`$targetDb` 只能为已授权的目标库。
先对演练库完成所有验证，再对独立部署目标执行。工具拒绝覆盖已有库、覆盖快照、向非空目标装载或在业务触发器已安装时重复装载。

```powershell
$snapshotPath = 'D:/restricted-backups/source-dev-final.sqlite3'
$targetDb = 'sfjzcms'
python tools/postgresql/migrate.py snapshot $snapshotPath
python tools/postgresql/migrate.py inspect $snapshotPath
python tools/postgresql/migrate.py schema $snapshotPath
python tools/postgresql/migrate.py provision-pg $snapshotPath $targetDb
python tools/postgresql/migrate.py load-pg $snapshotPath $targetDb
python tools/postgresql/migrate.py compat-pg $targetDb
python tools/postgresql/migrate.py objects $snapshotPath $targetDb
python tools/postgresql/migrate.py configure-local $targetDb
python tools/postgresql/migrate.py seal-pg $snapshotPath $targetDb
```

每条命令均应检查退出码；失败后不得继续执行后续命令。PowerShell 多行粘贴不会自动因前一行失败而停止。
`provision-pg` 只创建新库，不对其他库或原源库执行 DROP / TRUNCATE。
`load-pg` 在单一事务内 COPY 全部非生成列，按外键拓扑排序并保留自增高水位，
对所有源列做逐表规范化内容多重集合哈希；失败即回滚整批数据。
生成列的结果也参与对账。JSON 以精确十进制规范化，二进制不转文本，日期不经 UTC 隐式转换。

`compat-pg` 只在目标应用最新代码已存在的知识文档升级：
`sf_kb_document.plan_process` 与 `idx_kb_witness_lookup`。
原开发库缺少此升级，目标按已有 MySQL 升级脚本从明确关联的 RCA 工序回填；
保留原字段内容，包括审计姓名、用户 ID 和更新时间。不会从正式 MySQL 补数据。
供方模板查询使用现有 `plan_process_value` / `witness_point_value`，不恢复旧的展示名称存储口径。

`seal-pg` 保留原命令入口，执行全量对账并核对源触发器和自动更新时间触发器数量，
结果写入快照目录的 `verification-<database>.json`，不在数据库内创建或登记迁移状态。
报告表示本次数据装载检查通过，**不表示功能、并发或上线验收通过**。
应用按数据源 URL 连接数据库，不再执行数据库产品、版本、迁移标记、字段或索引启动门禁。
数据库结构和版本兼容性仍须在部署及显式迁移核验时确认。迁移工具自身的目标库范围保持不变。

## 演练启动

```powershell
java '-Duser.timezone=Asia/Shanghai' -jar liangyu-admin/target/liangyu-admin.jar --spring.profiles.active=test --server.address=127.0.0.1 --server.port=18765 --spring.quartz.auto-startup=false --sfjz.mail.enabled=false --sfjz.mail.paused=true
```

原配置邮件发送和 Quartz 均可启用，演练必须显式关闭，避免复制的队列产生真实外部动作。
当前缓存实现为进程内 `MyCache`，使用独立 JVM，切换时重启清理会话。
源 MySQL 的 RR 与 PostgreSQL RR 的锁后读语义不同；应用角色采用 READ COMMITTED，
继续保留现有行锁和 version 乐观锁，必须通过真实并发业务验收。

## 恢复与重跑

- `restore-mysql $snapshotPath sfjzcms_dev_restore_<run>` 只允许创建新的隔离恢复库，拒绝覆盖。恢复原 DDL、全量数据、触发器和例程并再次全量对账。
- 快照中断后的 `.partial` 只有在完整提交并且各表哈希一致时才可用 `finalize-snapshot` 完成落盘；未完成的文件不能伪装为有效快照。最终文件与 `.sha256` 必须一起保管。
- 演练库需重建时，只能核实本 run 的库名和所有连接后，在受控操作中重建；此工具不自动删库。
- 独立部署尚无正式 PG 新写入时，可保全目标后退回原独立 MySQL 系统。原开发库持续变化，不把它当冻结快照；恢复独立副本应使用最终快照创建新库。不能误连 master release 默认的 MySQL 正式库。
- 开放 PG 写入后，先停止该 PG 系统全部写入，保全新快照、邮件接受状态及新文件，再执行下述已演练的逆向流程；不接回仍在独立变化的原开发库。
- 已删除的 27 备份表只在明确灾备恢复时从删除前快照恢复，不作为日常回退或重跑的默认部分。

迁移期间不得执行 `sql/` 中的历史 MySQL 升级／回滚脚本。
尤其不能撤销姓名快照＋稳定用户 ID、容量字段、来源产品类型或工作流唯一键的当前契约。

新建环境从历史快照装载后、启用当前应用前，必须在目标库执行
`sql/sfjz_remove_ncr_pg_20261106.sql`，移除已退役的六个 NCR 字段；
该脚本不清空业务单据、流程或知识库历史，不删除附件。

新环境从历史快照装载后、启用当前应用前，还须执行
`sql/sfjz_rca_display_rename_pg_20261106.sql`，将 RCA 的当前显示名改为“意见整改单”，
并将新取号前缀改为 `YJZGD`。执行前按脚本范围备份配置；重复执行不会重置流水号或周期，
旧单号、历史通知/日志/邮件、用户正文及流程快照保持原样。现有三库也分别执行该迁移，
不得以重跑历史 MySQL 初始化脚本替代。回退时只按备份恢复目标名称、前缀及模板，禁止倒退流水号。


## PG 新写入后的逆向恢复（已演练）

```powershell
$template = 'D:/restricted-backups/source-dev-final.sqlite3'
$pgBackup = 'D:/restricted-backups/pg-before-rollback-<run>.sqlite3'
python tools/postgresql/migrate.py snapshot-pg $template sfjzcms $pgBackup
python tools/postgresql/migrate.py inspect $pgBackup
python tools/postgresql/migrate.py restore-mysql $pgBackup sfjzcms_dev_restore_<run>
```

导出 PG 当前全部表／列／行和序列高水位，使用一致 RR 只读快照；不只恢复迁移前数据。
模板文件 SHA-256 或实际表列与恢复契约不匹配时拒绝执行，不依赖数据库内的迁移标记。恢复到新 MySQL 库，拒绝覆盖。
目标新增的 plan_process／查找索引及两列 del_flag 容量在逆向 MySQL 合同中保留。
已实测 sfjzcms_test → pg-after-writes.sqlite3 → 新 MySQL
sfjzcms_dev_restore_pg_20261027，79 表、9,857 行、100 触发器、6 例程，全量内容通过。

MySQL 回退代码基线为 master 3191fa3aea77338541d547cc56c7b3bc26d810a9，
须应用本目录 `rollback-mapper-bindings.patch`（4 个 Java 文件）：

```powershell
# 在用于构建回退包的源文件副本中执行；不自动切换当前分支。
git apply --unidiff-zero --check <absolute-path-to>/rollback-mapper-bindings.patch
git apply --unidiff-zero <absolute-path-to>/rollback-mapper-bindings.patch
mvn -pl liangyu-admin -am package -Pdev -DskipTests
```

补丁只补原 XML 已需要而 Java 没传的审计／待办参数，不带 PG 语法，不改变业务规则。
显式把回退应用 URL 配置到新恢复库；不要执行历史业务 rollback SQL。
数据库恢复不能撤回 SMTP 接受、外部写入等副作用，恢复前保全投递状态／幂等键，不能全部重置待发。
没有 CDC，不承诺无停机即时逆向；RPO 以停写快照零未解释差异验收，RTO 在部署服务器实测。

## 验证结果与范围

- 原生基础 1,228、动态排序分支 1,412 场景通过；完整参数真实 DML 通过并回滚。
- 函数／触发器差分 160 项、宽松 unsigned 17 项、并发领取／乐观锁／登记／行锁 4 组通过。
- 隔离 HTTP 登录、基础列表、用户角色 CRUD、受限数据范围、越权拒绝、排序分页和新文件上传下载通过。
- 后端其余 653 项通过；原 SfWorkContactServiceImplTest 未改，117 项中的 24 项因现有创建人身份夹具失败，详细见原方案；不宣称全仓绿。
- 前端业务代码未改，5 套 21 项契约通过；RelatedKnowledgeModal 的现有 matchMedia 测试环境问题不做无关修复。
- 远程空闲连接偶发等待按用户要求记录，不保留额外网络／Druid 调优；仍保留原池参数。JVM 时区由部署命令设置。
- 未做浏览器、真实 SMTP、正式调度作业、长期压测或新服务器上线；上线在新服务器完成受控冒烟和备份配置。

最终快照 SHA-256：64f1dce9583f57b0997bb2fffe3de12c6d1880bf300853bbeb6b9ba905faf82f。
报告、快照和运行制品清单位于 Git 外受限目录
`D:/liangyu/code/.codex-backups/sfjzcms-postgresql/20261027/`。

回退 MySQL 包已在独立恢复库实际启动，11 项 HTTP 检查通过（rollback-api.json）。
MySQL master 回退构建复跑的原工作联系单 24 个失败用例与 pssql 完全相同。
本轮临时测试源码／密码夹具已删、验证进程已停；受限目录 runtime、rollback-build 的剩余临时构建文件及 __pycache__ 删除被自动审核以 blocked by policy 拒绝，未继续尝试；这些不参与部署，备份／报告／回退 jar 保留。
