# HRP生产人员组织同步

## 1. 范围与运行方式

本功能同步现有 `sys_dept`、`sys_user` 和HRP岗位表 `sys_hrp_post`，复用既有 Quartz 基础表。`sys_dept` 增加可空 `hrp_dept_code varchar(64)` 和活动组织编码唯一索引，稳定保存HRP编码与本地ID的对应关系。2026-11-10 起新增岗位：`sys_hrp_post` 只由HRP同步维护，不提供人工维护入口；`sys_user` 增加 `post_id`（关联岗位）和 `job_title`（HRP职务原文），用户管理列表只读展示“岗位”“职务”两列并可导出。执行结果写应用日志，不另建映射文件或任务历史表。

本次目标是把HRP返回的全部组织、部门和人员记录自动导入本地公司 `100`，按原有数据关系建立部门层级；本地无需先手动创建部门或逐项对照。已有公司名称、状态、层级和主键保留，HRP公司根只绑定到它，不另外创建一家公司。

每月 **1 日 02:00，Asia/Shanghai** 同步一次，按组织、岗位、人员顺序写入。错过的月度任务不立即自动补执行，可由超级管理员手动补跑。集成代码默认关闭；当前release配置已开启，test配置仍关闭。缺少配置不会阻止CMS其他功能启动。

生产基础地址为 `http://10.16.88.20:84/prod-api-other/hrp_api`，测试基础地址为 `http://10.16.128.83:92/stage-api-other/hrp_api`。组织、岗位、人员相对路径统一生成为 `/{channel}/dept_list`、`/{channel}/position_list`、`/{channel}/staff_list`。release配置内置渠道 `ds`；签名盐不再写入代码仓库，生产启动时必须通过环境变量 `HRP_SIGN_SALT` 提供（例如在 `start.sh` 中导出），未提供时 `config-status` 返回未就绪、月度任务记录失败且不写库。`ds` 是否已开通 `position_list` 授权，需先在测试地址调通后确认。代码每次自动生成时间戳和签名。

## 2. 配置

先执行第5节的PostgreSQL升级SQL，再修改 `liangyu-admin/src/main/resources/application-release.yml` 中的 `integration.hrp`，按现有流程自行打包、上传并以 `release` Spring Profile 运行，无需客户另放外部 YAML。此次有结构升级，不能只替换JAR而漏执行SQL。

测试使用 `application-test.yml` 和 `test` Profile，生产使用 `release` Profile。目标公司通过 `company-id: 100` 指定；不再使用 `company-codes` 和 `department-mappings`。根编码 `company-code` 可留空，由程序从完整HRP组织树识别，不需要用户逐部门映射。

| 配置 | 设置方式 |
| --- | --- |
| `enabled` | `true` 开放查询、预检；默认 `false` |
| `write-enabled` | 首次保持 `false`，预检确认后改为 `true`；只控制 HRP |
| `base-url` | 填当前环境的HRP基础地址，不包含渠道或具体接口名；各Profile已分别配置测试/生产地址 |
| `channel` | 填获准使用的渠道名，不含 `/`；release已固定为用户确认的 `ds`，test支持 `HRP_CHANNEL` |
| `sign-salt` | 当前环境授权提供的签名盐；release与test均从环境变量 `HRP_SIGN_SALT` 读取，不提交到仓库 |
| `start-date` | 接口方确认可覆盖全部所需组织/人员的日期，格式 `yyyy-MM-dd`，必填 |
| `end-date` | 显式配置为 `today` 表示执行当天（上海时间），或填固定的 `yyyy-MM-dd`；不允许空白 |
| `company-id` | 已存在且正常的本地顶层公司ID，现场为 `100`；程序不会自动另建或换掉该公司 |
| `company-code` | 可选的HRP根节点 `deptId`；当前留空自动识别，不能把未确认的测试候选值直接写成生产事实 |
| `page-size` / `max-records` | 默认每页 100、单类快照最多 100000 条；超过上限直接终止 |
| `connect-timeout-ms` / `read-timeout-ms` | 默认 5000 / 30000 毫秒 |
| `max-retries` / `retry-delay-ms` | 生产配置瞬时网络失败最多重试 2 次，间隔以 250 毫秒递增；测试配置不自动重试，业务失败不重试；按授权额度调整 |

日期参数名是 `updateStartDate`、`updateEndDate`，不是CMS注册时间；接口具体按哪个时间字段过滤、边界是否包含仍以HRP方定义为准。当前release起点按用户要求填写 `2019-01-01`，截止执行当天。完整同步是读取这一日期范围返回的全部分页，是否覆盖HRP全部历史仍需接口方确认，程序不能获取接口未返回的数据。

例如渠道为 `ds` 时，实际路径分别为 `/ds/dept_list` 和 `/ds/staff_list`。原 `staff-path`、`department-path` 已由统一的 `channel` 替代。授权渠道与签名盐是两项配置，不能与组织树中的公司根编码混淆。

现场组织配置只需：

```yaml
integration:
    hrp:
        company-id: 100
        company-code: ""
```

首次从HRP明确的根节点父子关系识别唯一根；未返回根记录时可依据规范、无环且与父级一致的 `ancestors` 识别，并要求有根编码的直接父级引用。首次识别后把根码绑定到公司100，后续沿用该关联，不因返回顺序或日期窗口变化重新分配公司ID。多根、根变化或无法唯一识别会报错，不随意选一个；即使配置了 `company-code`，也不能绕过实际根的一致性校验。接口完全没有组织记录时不猜测根，人员仍可按部门待匹配策略入库。

新部门由数据库自增分配本地ID，并把HRP `deptId` 原样保存在 `hrp_dept_code`，不把外部编码转换为本地主键。后续按此字段定位原部门，即使名称或上级改变，仍更新原ID。HRP编码保留前导零，可包含非数字字符。人工编辑部门不会清空绑定；同名未绑定部门不自动合并，遇已逻辑删除的绑定不删除重建或静默恢复。

人员部门无法匹配、未提供、已停用或同步失败时：新增人员显式保存 `dept_id=NULL`，保持未激活、无角色；已有人员保留原 `dept_id`，其余有效资料照常同步。修正HRP组织数据后再次同步即可补齐部门。匹配不到不会创建“临时公司/部门”，也不会清空已有人员的部门。

HRP公司根关联本地公司100；其他部门跟随HRP父级关系。缺失的上级只可复用已持久绑定且属于公司100的原部门，不按名称猜测或胡乱挂平。仍遵循系统最多5级、同级名称不重复的约束，超限等真实数据问题计入跳过原因。已有部门移动时一并更新其下级祖级路径，保持本地引用完整。

## 3. 管理员调用

全部接口只允许当前系统超级管理员（`userId=1`），沿用现有登录 Token。无需请求体，不接受客户端提供远端地址或日期，以服务端配置为准。

| 方法与后端路径 | 作用 |
| --- | --- |
| `GET /system/hrp/config-status` | 只检查YAML配置，返回日期、开关和调度时间，不显示签名盐，不访问HRP或数据库；不代表结构升级已完成 |
| `POST /system/hrp/preview` | 完整拉取并模拟同步，返回新增/更新/跳过统计与问题样例，不写业务数据 |
| `POST /system/hrp/sync` | 提交到现有 Quartz 后台执行，立即返回 `executionId`；提交成功不代表同步成功 |

现场 Nginx 若沿用 `/api/` 代理，外部路径为 `/api/system/hrp/...`。例如管理员登录后，在浏览器开发者工具中使用现有 Token，或在现场终端执行：

```bash
read -rsp '管理员 Token: ' HRP_ADMIN_TOKEN; echo
curl -fsS -H "Authorization: Bearer $HRP_ADMIN_TOKEN" \
  http://127.0.0.1:8080/system/hrp/config-status
curl -fsS -X POST -H "Authorization: Bearer $HRP_ADMIN_TOKEN" \
  http://127.0.0.1:8080/system/hrp/preview
```

预检通过后再开启写入。先备份相关数据，再用相同方式 POST `/system/hrp/sync`。实际补跑还要求全局 `spring.quartz.auto-startup=true` 且 Quartz 正在运行；现有正式启动脚本如已覆盖该参数，继续沿用。不要为了 HRP 反复暂停或重启邮件作业。

预检为同步 HTTP 请求，会完整请求组织和人员的全部分页，同样消耗授权调用额度；实际同步也会重新查询，避免重复点击预检/补跑。配置状态检查不调用HRP。大数据量预检可能超过 Nginx 超时，可从现场服务器直连 `127.0.0.1:8080`；实际写入在后台执行。结果在应用日志搜索返回的 `executionId`，查找“HRP同步开始”“HRP同步结束”或“HRP同步失败”。结束结果含两类抓取数、创建/更新/跳过数、问题总数及最多 200 条问题样例。

`usersDepartmentPending` 是已成功保存但部门待匹配的完整人数，已计入 `usersCreated` 或 `usersUpdated`，不计入人员跳过数。`pendingDepartments` 独立保留最多200条样例，包含工号、HRP部门编码及“新增暂空/已有保留”的处理说明，不会被组织跳过问题挤占。无数据库任务历史查询页；日志轮转后应按现有日志归档方式保留。

正式目录沿用现有启动脚本时，可在Linux查看本次执行：

```bash
tail -f /home/sfjz/logs/app.log
# 将返回的执行标识填入引号中，查看这一次的开始、结束或失败。
grep -F '这里填executionId' /home/sfjz/logs/app.log
```

“同步结束”表示任务已完成处理，不保证每条都成功。核对 `departmentsFetched = departmentsCreated + departmentsUpdated + departmentsSkipped`、`postsFetched = postsCreated + postsUpdated + postsSkipped`、`staffFetched = usersCreated + usersUpdated + usersSkipped`；正常完整落库应同时满足三类 `Skipped=0`。人员归属全部补齐还应满足 `usersDepartmentPending=0`、`usersPostPending=0`；`pendingPosts` 最多200条样例，含工号和HRP岗位编码。公司根绑定到原公司时计入 `departmentsUpdated`。有问题先按 `issues` 修正后重跑，不能只看到HTTP 200就判断完整同步成功。

## 4. 数据更新规则

- `staffNo` 按字符串精确匹配本地 `userName`，保留前导零。接口数值化的工号不尝试修复或模糊匹配。
- 新人员创建内部账号（`userType=00`、`status=0`、`activeFlag=N`），初始密码 `sfjz@123` 以 BCrypt 保存，无角色，需要管理员按现有流程激活并分配角色。
- 已有人员按工号找到原 `user_id` 后原位更新，只覆盖有效的姓名、电话、邮箱和已匹配部门。空白姓名/联系方式不清空旧值；部门未匹配时保留原部门，密码、角色、激活状态、账号状态、用户类型等保持原值。
- 重复工号、联系方式冲突、无效字段等真实数据错误仍按记录报错，不任取一条覆盖；部门未匹配本身不再作为人员失败原因。
- 同工号已有逻辑删除账号时报告问题，不自动恢复或另建新ID，需管理员核对原账号；包含历史删除记录的本地重复工号同样不任取一条覆盖。
- 重复执行不删除重建组织或人员：已有部门保持 `hrp_dept_code` 定位到的 `dept_id`，已有人员保持按工号查到的 `user_id`，不重置角色关系、密码或账号状态。
- HRP `isDelete=1` 的组织同步为停用且保留记录。人员状态不用于停用本地账号；人员不在本次结果中也不删除或停用。
- 岗位按 `postCode` 字符串定位 `sys_hrp_post.hrp_post_code`，新岗位用本地自增 `post_id`，重复同步原位更新名称、所属部门和状态并保留 `post_id`；`isDelete=1` 停用保留，本次未返回的岗位不删除。所属部门按HRP组织编码匹配本地部门，匹配不到时岗位仍保存、`dept_id` 为空；HRP重复岗位编码不任取一条覆盖。
- 人员 `position` 按岗位编码关联 `sys_user.post_id`，`job` 原文写入 `job_title`。岗位匹配不到时新增人员暂空、已有人员保留原岗位，计入 `usersPostPending`；职务为空不清空旧值。
- 先成功取得组织、岗位、人员全部分页，再开始本地写入；分页异常、总数变化、重复页或网络重试耗尽时不进入写入阶段。
- 实际同步逐条事务提交；后续单条失败不回滚此前已成功记录。预检基于当时的数据，不保证后续执行期间本地/HRP 数据不会变化。

已有 Quartz 集群互斥和 PostgreSQL 事务锁共同避免 HRP 写入重叠。每条记录单独提交需要额外数据库连接；部门创建会在短事务内维护现有 IDENTITY 序列高水位，适用于项目生成的默认 `CACHE 1` 序列。若现场曾改大序列缓存或通过其他连接显式导入ID，须先在停写窗口由DBA校正高水位及缓存，不能依赖应用清除其他会话已缓存的序列值。数据库账号应拥有现有表所需的读写权限及部门序列读取/更新权限，不需要建表权限。

## 5. 备份、回退与验证边界

本次新增字段和唯一索引，必须先执行 [PostgreSQL升级SQL](../../tools/postgresql/hrp_dept_code_upgrade_20261028.sql)，再部署新版JAR。SQL不改变原主键，也不插入或删除任何组织、人员数据；可重复执行，遇锁等待超过5秒或目标库不符会报错。HRP同步执行前会只读检查有效索引、字段和目标公司，未就绪时在请求HRP之前停止，避免消耗额度。

例如将升级SQL上传到 `/home/jianzao/hrp_dept_code_upgrade_20261028.sql` 后，在有PostgreSQL客户端的终端执行：

```bash
psql -h 10.16.88.174 -p 5432 -U postgres -d sfjzcms -W \
  -v ON_ERROR_STOP=1 -f /home/jianzao/hrp_dept_code_upgrade_20261028.sql
```

正向业务DML位于 `mapper/system/HrpSyncMapper.xml`。新增人员使用HRP专用有限字段INSERT，显式写入可空部门；人工用户管理SQL不改。源码schema允许 `sys_user.dept_id` 为空，如现场另设非空约束会报告失败，不擅自改表。本次开发不访问生产HRP或生产数据库，也不替用户生成发布JAR。

同步会覆盖现有人员资料及组织关系，不能仅通过关闭开关反向恢复。首次写入前，按现场备份规范备份 PostgreSQL 中的 `sys_user`、`sys_dept`、相关序列及必要关联数据，记录备份时间，保留原始 HRP 配置和本次执行标识。已有备份工具可用时，优先采用一致性数据库备份，避免从不同时间点分别导出关联数据。

程序回退先关闭 `integration.hrp.write-enabled` 并重启，确认在途HRP作业已结束，换回不依赖新字段的旧JAR后，才可执行 [结构回滚SQL](../../tools/postgresql/hrp_dept_code_rollback_20261028.sql)。该SQL不会删除部门或人员，但会丢失HRP编码关联；若再次升级，必须先从备份恢复关联，不能把已有自动部门当新部门导入。业务数据恢复由DBA按备份核对本次影响记录执行，不能盲目覆盖同步后人工修改。序列推进不能随普通事务回滚，但不改变已有主键。

兼容性边界：现有 `tools/postgresql/recovery.py` 的PG→MySQL回退会严格比较列集合，增加此字段后会拒绝直接回退。未修改该安全校验；若确需走旧回退流程，应先完整备份HRP关联，再按上面的旧JAR/结构回滚顺序处理。没有备份时不承诺完整恢复。

岗位为第二次结构升级：先执行 [岗位升级SQL](../../tools/postgresql/hrp_post_upgrade_20261110.sql)，再部署新版JAR；用户列表查询会关联 `sys_hrp_post`，漏执行SQL会导致用户管理列表报错，HRP同步也会在请求HRP前停止。回退时先换回不依赖岗位的JAR，再执行 [岗位回滚SQL](../../tools/postgresql/hrp_post_rollback_20261110.sql)；该脚本删除岗位表及用户的 `post_id`、`job_title`，这些数据均可重新同步恢复。

2026-11-10 代码从旧工作副本迁回主线时，下述21项历史测试文件已缺失。主线现有 `HrpClientTest`（文档示例签名、分页、总数变化、业务失败、岗位与人员岗位/职务解析）与 `HrpSyncWriterTest`（部门/岗位重复同步ID稳定、预检不写库、岗位停用、人员岗位职务关联与保留旧值），均使用测试替身，不访问HRP或数据库。历史记录：本轮通过21项聚焦测试：18项使用本机独立PostgreSQL18.6集群执行真实Mapper、事务、表锁、advisory锁、IDENTITY序列及原始升级/回滚SQL，3项使用本机HTTP服务验证分页顺序变化、跨页重叠与正常完整分页，未连接任何业务库或外部HRP。数据库测试与项目实际配置一致，不开启全局驼峰转换，专用Mapper采用显式字段映射。覆盖首次导入与重复ID稳定、字符串编码、组织改名/移位及人工下级路径、公司根自动识别与持久绑定、显式根配置的一致性校验、畸形祖级路径零绑定、缺失旧上级复用、预检不写库也不推进序列、迁移/公司前置门禁、第二接口失败零写入、循环/重复/逻辑删除/同名/停用/超层级处理、重新启用部门的最新状态、人员部门待匹配入库及旧密码角色状态保护。数据库测试中的远端HRP返回由测试替身提供，不消耗调用额度。

此前签名、实际HTTP路径、分页/重试、配置绑定、管理员权限、上海时区月度调度及后台执行标识已做过独立聚焦验证。生产可达性、HRP实际日期语义、生产完整数据和现场序列权限/触发器/字段约束仍需上线前预检与联调确认。按项目规范，本轮临时测试和隔离数据库在交付前清理，交付后执行不依赖临时测试的最小编译。
