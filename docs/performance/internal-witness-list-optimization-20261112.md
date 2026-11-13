# 厂内见证计划列表优化与复测（2026-11-12）

`GET /api/planManagement/internalWitnessPlan/list` 已完成本轮优化。最终 6 个场景共 186 次成功响应全部小于 1000ms；默认场景首次 751.62ms、最大 923.36ms。

## 口径与范围

- 复用现有前端代理 `http://localhost:8000` 和后端开发服务；Java 21、Spring Boot 4.0.6、PostgreSQL `sfjzcms_dev/public`。只读连接核实目标；未改表、索引、业务数据或用户配置。
- 使用 admin 有效登录，正常单请求负载；每场景首次成功请求及随后连续 30 次，时间包含代理、鉴权、数据库往返、业务组装、序列化与完整响应传输。JSON 解析在计时结束后进行。
- 普通列表严格按 `<1000ms`；未使用 2 秒放宽、跨请求业务缓存、预读列表或排除慢样本。采样写系统 TEMP，结束后汇总证据，避免开发目录监控干扰。
- 本轮优化前重新采集默认场景 31 次；其余 5 个变体各 1 次作数据等价基线。先前[全接口复查](api-performance-recheck-20261112.md)保持历史原值，其默认最大值为 1573.63ms。

## 最终复测

| 场景 | 返回/总数 | 优化前最大 ms（次数） | 优化后首次 ms | 最大 ms | P95 ms | 次数 | SQL/请求 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 默认第 1 页 / 20 条 | 20/70 | 1757.15（31） | 751.62 | 923.36 | 758.76 | 31 | 3 |
| 仅自己 / 20 条 | 20/43 | 1440.88（1） | 737.28 | 737.28 | 655.18 | 31 | 3 |
| 第 2 页 / 20 条 | 20/70 | 1095.64（1） | 457.08 | 672.35 | 624.70 | 31 | 3 |
| 第 1 页 / 50 条 | 50/70 | 2427.53（1） | 821.14 | 821.14 | 773.89 | 31 | 3 |
| 工号筛选 | 5/5 | 803.30（1） | 492.94 | 492.94 | 445.75 | 31 | 3 |
| 工号升序 | 20/70 | 1496.88（1） | 447.35 | 807.78 | 688.81 | 31 | 3 |

同口径默认最大耗时从 1757.15ms 降至 923.36ms，降低 47.5%。
SQL 次数取每个场景前后 Druid URI 统计差量，覆盖全部最终样本；每场景 31 次请求 / 93 次 JDBC 执行。首次请求也单独记录 SQL 差量。全局 SQL 追踪中的后台 Quartz 不计作该接口查询。

## 修改与准确性

- 主列表、分页计数、过滤排序、控制器权限表达式及响应字段保持不变。当前页通知摘要、字典、有效负责人、原核电引用版本、流程实例/任务/日志，以及实时启用配置、发布快照和菜单新增权限合并读取。原单项 Mapper 与合并查询共用 SQL 片段。
- 办理与撤回继续调用原判权；只在同一请求内复用完整事实。首节点发起事实按表单和用户匹配，另一用户不能沿用权限；正常返回和异常均恢复或清理上下文。无完整事实的其它列表保持原查询路径。
- 就绪前初始化 JSON、SQL 绑定与解析元数据；仅准备 SQL，不执行列表查询，不保存业务结果。
- 6 个场景优化前后完整 JSON 逐字段相等，包含总数、全部行、行序、状态、通知摘要、字典显示、负责人、原引用版本及 `canOperate/canWithdraw`。最终每次响应的规范化 SHA-256 均与对应基线相同；原始字段未删减。

## 真实数据库验证

- 在已核实的 `sfjzcms_dev/public` 开启只读、可重复读事务，比对合并结果与原单项查询：字典 3 组、负责人、引用版本、通知、流程、启用配置、发布快照与新增权限全部一致。字段 317 项、索引 71 项核对随 JSON 交付。
- 当前页真实参数执行 `EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON)`：Planning 5.457ms，Execution 20.431ms。实例、任务、日志、通知、字典和核电计划使用既有索引；排序在内存完成，未出现磁盘排序。小型用户角色关联顺序扫描保留；无需新增索引。
- SQL 全文、参数、执行计划和逐组等价结论见配套 JSON。

## 正式回归与共享路径

- 167 项聚焦 JUnit 回归通过，失败/错误/跳过均为 0。覆盖真实流程判权等价、最新正向推进人、通知状态与人工关闭、空页、失效用户、跨请求日志和权限变化、跨用户/表单隔离、异常清理、分页对象及旧导出路径。
- 新增 `SfInternalWitnessPlanListPermissionsTest`、`SfInternalWitnessListReadContextMapperTest`；补充控制器元数据初始化不调用业务服务的回归。MyBatis 实际展开验证原 SQL 片段和空 ID 边界。
- 命令：

```powershell
mvn.cmd -o -pl liangyu-admin -am test -Dmaven.resources.skip=true -Dtest=SfInternalWitnessPlanListPermissionsTest,SfInternalWitnessListReadContextMapperTest,SfInternalWitnessPlanCurrentViewExportServiceTest,SfInternalWitnessAgreementPointOptionsTest,SfInternalWitnessPlanArchiveSyncEntryTest,SfInternalWitnessNuclearRevisionMapperTest,SysWorkflowAnalysisBatchTest,SysWorkflowCommunicateRuntimeActionTest,SysWorkflowPostAssigneeTest,SysWorkflowStartPermissionMapperTest,SfInternalWitnessPlanControllerCurrentViewExportTest,SfInternalWitnessPlanCompleteExportContractTest -Dsurefire.failIfNoSpecifiedTests=false
```

测试前将本轮修改的 Mapper XML 同步到 `target/classes`；编译结束才显式触发原 DevTools 重载，核实新服务就绪和新登录态。

| 共享列表路径 | 返回/总数 | 首次 ms | 最大 ms | P95 ms | 次数 | 结论 |
| --- | ---: | ---: | ---: | ---: | ---: | --- |
| `/api/planManagement/cnncQualityPlanChange/list` | 18/18 | 735.33 | 735.33 | 602.35 | 31 | 已达标 |
| `/api/planManagement/nuclearQualityPlan/list` | 20/78 | 717.46 | 717.46 | 697.80 | 31 | 已达标 |
| `/api/planManagement/qualityMonitorRelease/list` | 11/11 | 652.77 | 910.50 | 761.30 | 31 | 已达标 |
| `/api/planManagement/rca/list` | 15/15 | 589.48 | 589.48 | 578.30 | 31 | 已达标 |
| `/api/planManagement/witnessNotice/list` | 20/27 | 729.53 | 729.53 | 726.97 | 31 | 已达标 |
| `/api/workContact/internalContact/list` | 20/27 | 578.14 | 585.13 | 578.14 | 31 | 已达标 |
| `/api/workContact/dqtUpload/list` | 8/8 | 173.15 | 173.15 | 167.57 | 31 | 已达标 |

共享路径只作读取回归，未对其它接口实施优化；各场景 SQL 差量和完整响应摘要见 JSON。

## 保留的优化过程样本

| 实现阶段 | 默认首次 ms | 默认最大 ms | 默认 P95 ms | 结论 |
| --- | ---: | ---: | ---: | --- |
| 本轮原始基线 | 1731.97 | 1757.15 | 1731.97 | 仍不达标 |
| 批量撤回事实 | 1421.66 | 1421.66 | 1129.08 | 仍不达标 |
| 共用办理与撤回事实 | 1409.79 | 1409.79 | 1153.37 | 仍不达标 |
| 合并展示信息 | 1172.82 | 1172.82 | 995.18 | 仍不达标 |
| 合并通知与流程事实 | 1098.02 | 1098.02 | 625.30 | 仍不达标 |
| 提前建立投影解析元数据 | 1030.20 | 1030.20 | 681.68 | 仍不达标 |
| 提前绑定主查询及计数 | 1000.06 | 1000.06 | 902.04 | 仍不达标 |
| 合并首节点发起事实（最终） | 751.62 | 923.36 | 758.76 | 已达标 |

以上历史慢样本全部保留在配套 JSON；各阶段各变体也完整保留，不混入最终统计。第 5 阶段工号筛选 URI 统计额外观察到 1 次请求，已保留差量并标记，不将它伪装为 31 次纯采样计数。

## 范围与回滚

- HTTP 实测仅用 admin；普通用户、非本人、无新增权限和其它表单通过正式回归验证。按用户只读要求，未做业务写接口、实库角色变更或实库写后读测试；未做浏览器验收或生产并发压测。
- 前端无本轮代码修改。后端修改限本接口读取路径、同源 SQL 片段、调用内事实复用、元数据初始化和正式测试；保留原有 `application-dev.yml` 用户改动。未创建分支、提交、推送或 PR。
- 工作区另有前端及 `TableConfigurationRegistry` / `TableConfigurationRegistryTest` 的并行改动，均保留，未纳入本次优化。建议本任务后端提交说明：`perf: 合并厂内见证计划列表读取并复用请求内流程事实`；前端无本任务提交内容。
- 回滚：仅撤销本轮代码和新增测试对应改动，重新编译并重载服务；保留用户已有配置和历史复查证据。无数据库结构或业务数据回滚。
- 复用原 Java PID 40784（8080）与前端 PID 41072（8000），未新增服务实例；本轮临时采样、编译进程结束后退出，临时凭证、探针和原始工作副本清理，仅保留正式证据。

[完整复测、SQL、执行计划与历史样本](internal-witness-list-optimization-20261112.json)
