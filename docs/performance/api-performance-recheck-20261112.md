# 接口执行时长只读复查（2026-11-12）

本轮发现 **4 条成功响应超限接口**。扫描当前业务/系统路由 559 条，相对 11 月 4 日基线新增 40 条；累计采样 4962 次，覆盖 178 条路由。只对本轮列明的读取、预览、下载等场景作结论，写接口按用户确认未执行。

## 口径与范围

- 普通完整成功响应严格小于 1000ms；具有数据量依据的大量读取或批量合并才可严格小于 2000ms。本轮确认超限项均为普通 1000ms 接口。核电计划 408 的封面预检/下载已核实合并 408、406、404 共 3 个历史版本，按既有多对象合并例外使用 2000ms；原采样 1000ms 比较值保存在 recordedThresholdMs，没有删除样本。
- 当前已运行的本地 8000 代理 → 8080 后端，真实 admin 登录；计时覆盖完整响应体。未新启服务、未重启 JVM、未改代码/配置、未主动写业务数据；接口自身既有会话及访问审计行为保持原样。
- 每个达标场景为首次成功请求及连续 30 次成功请求。首次不是冷 JVM 首次。未采 SQL 次数、并发或压力结果，因此“已达标”只表示列明 HTTP 场景时长。
- 使用既有业务记录读取；没有创建、提交、导入、邀请、重发或删除业务单据。没有浏览器验收。
- 前期逐次把采样证据写入项目目录时，观测到额外链路等待；改在系统 TEMP 记录后，同一无数据库状态接口从约 0.7–1.3 秒恢复到正常毫秒级。目录监听与文件 I/O 的具体占比未分离。旧样本全部单列到 JSON 的 diagnosticWatchDirectorySamples，不伪装成正常负载下的业务超时，也不静默删除。

## 已确认超限清单

| 方法 | 接口 | 首次ms | 最大ms | P95ms | 样本 | 基线最大ms |
|---|---|---|---|---|---|---|
| GET | `/api/getInfo` | 1624.35 | 1630.04 | 1625.39 | 31 | 343.1 |
| GET | `/api/planManagement/internalWitnessPlan/list` | 1573.63 | 1573.63 | 1571.49 | 31 | 710.9 |
| GET | `/api/planManagement/internalWitnessPlan/template/component-tree` | 1396.91 | 1446.02 | 1405.62 | 31 | 486.4 |
| GET | `/api/getRouters` | 989.73 | 1013.97 | 1011.57 | 31 | 979.0 |

基线最大值来自 2026-11-04 报告，仅供追溯；本轮数据和环境未证明与历史完全相同，不能仅按差值断言某次提交导致回退。接口参数、业务 ID、响应字节数和每次时长见 JSON。

## 失败、拒绝或缺少代表性结果时的慢响应

以下请求的等待同样超过门禁，但没有取得对应业务完整成功响应，须与上表分开；其成功路径性能仍为未验证。

| 方法 | 实际接口 | 最大ms | 样本 | 原因 |
|---|---|---|---|---|
| GET | `/api/planManagement/nuclearQualityPlan/413/versions` | 45002.13 | 1 | ReadTimeout |
| GET | `/api/planManagement/nuclearQualityPlan/413/cover-word/check` | 4578.82 | 1 | 外部握手失败或业务预检未通过 |
| GET | `/api/planManagement/nuclearQualityPlan/409/cover-word/check` | 1447.78 | 1 | 外部握手失败或业务预检未通过 |
| POST | `/api/system/mail/runtime/check-connection` | 10076.92 | 1 | 外部握手失败或业务预检未通过 |

## 临近门禁（本轮尚未超限）

| 方法 | 接口 | 上限ms | 最大ms | P95ms |
|---|---|---|---|---|
| GET | `/api/planManagement/internalWitnessPlan/template/work-areas` | 1000 | 940.03 | 937.85 |
| GET | `/api/planManagement/qualityMonitorRelease/options` | 1000 | 960.45 | 959.44 |
| GET | `/api/planManagement/rca/options` | 1000 | 959.05 | 958.83 |
| GET | `/api/planManagement/witnessNotice/list` | 1000 | 908.61 | 725.74 |
| GET | `/api/planManagement/witnessNotice/meta` | 1000 | 950.63 | 945.32 |
| GET | `/api/planManagement/nuclearQualityPlan/408/cover-word/check` | 2000 | 1839.33 | 1619.61 |
| GET | `/api/planManagement/nuclearQualityPlan/408/cover-word` | 2000 | 1979.36 | 1715.54 |

核电封面三版本合并样本：完整 Word 响应 999934 字节，31 次成功样本最大 1979.36ms，距 2000ms 上限仅 20.64ms；预检最大 1839.33ms。若未来要求此类合并也统一按 1000ms，则这两个场景均超限；当前按已有允许的合并场景口径列为临界风险。

## 后续定位线索（未实施优化）

- `GET /api/getInfo`、`GET /api/getRouters`：动态权限/菜单快照与菜单节点读取是共同检查点；getInfo 还增加了页面样式偏好读取。这里只标记调用链，尚无 SQL 分段证据确认各自占比。
- 厂内见证列表：`SfInternalWitnessPlanServiceImpl.selectInternalWitnessPlanList(..., userId)` 遍历记录执行 `enrichWithdrawPermission`，后者调用 `canWithdrawWorkflowInstance`，可继续读取实例与上一节点日志。
- 厂内见证模板部件树：`selectTemplateComponentTree` 循环中调用 `dictName`；`findEnabledDictData` 每次读取字典。Java 会先计算 `firstNotBlank` 的全部实参，因此已有名称并不会跳过该读取。
- 核电封面预检/下载：`SfNuclearQualityPlanDocumentService.prepare` 遍历历史版本，`signers` 针对版本继续读取流程实例、任务、日志及签字人，并校验源文件与签名。预检和下载均重复执行完整准备流程；精确数据库/文件耗时占比仍需后续采集。
- 其余超限详情和文件接口，应沿报告中的 Controller → Service → Mapper 定位；本轮没有更改缓存、权限、事务、数据完整性或返回时点。

## 外部依赖与新增接口风险

- 档案链接 `GET /api/archive/generateLink`：同步请求外部档案服务，默认连接/读取超时 5000/10000ms；未取得有效档案编号与成功外部样本，属于静态风险，不能据此认定本轮成功请求已超限。
- HRP `POST /api/system/hrp/preview`：同步串行拉取组织、岗位、人员的全部分页，并逐人员预检；默认单次读取 30000ms，可有限重试。没有成功完整 HRP 快照，不认定达标。`/sync` 为任务入队接口，本轮未触发任务。
- NAUTHM `POST /api/sso/login`：新增外部认证路径默认连接/读取 2000/5000ms；没有上游合法门户令牌，未验证成功登录。
- 计量报告：同步读取元数据与 PDF，默认连接/读取 5000/30000ms；查询成功还会形成材料副本，本轮按只读范围未执行。
- 新增的保存、重发、上传、同步和既有改动写接口，均列为未验证；未以校验拒绝或“任务已提交”替代完整业务成功时长。

### SMTP 连接检查（外部诊断）

| 方法 | 接口 | 最大ms | 合法成功样本 | 说明 |
|---|---|---|---|---|
| POST | `/api/system/mail/runtime/check-connection` | 10076.92 | 0 | SMTP 握手成功才计作成功；失败耗时与业务成功耗时分开 |

## 覆盖与证据

| 状态 | 路由数量 |
|---|---|
| 已达标 | 144 |
| 仍不达标 | 4 |
| 未验证 | 411 |

所有场景与逐次样本、请求参数、业务 ID、非空行数、文件响应字节数、校验结果和新增路由列表保存在 [JSON 证据](api-performance-recheck-20261112.json)。业务写接口与缺少合法数据/外部依赖的接口均保留为未验证，不能将 559 条路由扫描数量理解为全量性能验收通过。

## 新增接口逐项结果

| 方法 | 接口 | 状态 | 原因 |
|---|---|---|---|
| GET | `/api/basicSettings/witnessTemplate/process-options` | 已达标 | 仅所列只读 HTTP 场景首次及连续 30 次成功响应达标；不代表 SQL 追踪、并发或所有数据规模验收 |
| GET | `/api/archive/generateLink` | 未验证 | 本轮未取得该路由合法且有代表性的成功样本 |
| POST | `/api/planManagement/componentPlan/detail/list` | 已达标 | 仅所列只读 HTTP 场景首次及连续 30 次成功响应达标；不代表 SQL 追踪、并发或所有数据规模验收 |
| POST | `/api/planManagement/componentPlan/detail/filter-options` | 已达标 | 仅所列只读 HTTP 场景首次及连续 30 次成功响应达标；不代表 SQL 追踪、并发或所有数据规模验收 |
| POST | `/api/planManagement/componentPlan/importPreview` | 未验证 | 按用户确认不执行写操作 |
| POST | `/api/planManagement/productionSchedule/detail/list` | 已达标 | 仅所列只读 HTTP 场景首次及连续 30 次成功响应达标；不代表 SQL 追踪、并发或所有数据规模验收 |
| POST | `/api/planManagement/productionSchedule/detail/filter-options` | 已达标 | 仅所列只读 HTTP 场景首次及连续 30 次成功响应达标；不代表 SQL 追踪、并发或所有数据规模验收 |
| POST | `/api/planManagement/productionSchedule/importPreview` | 未验证 | 按用户确认不执行写操作 |
| POST | `/api/planManagement/internalWitnessPlan/nuclear/preview` | 已达标 | 仅所列只读 HTTP 场景首次及连续 30 次成功响应达标；不代表 SQL 追踪、并发或所有数据规模验收 |
| GET | `/api/planManagement/internalWitnessPlan/nuclear/projects` | 已达标 | 仅所列只读 HTTP 场景首次及连续 30 次成功响应达标；不代表 SQL 追踪、并发或所有数据规模验收 |
| GET | `/api/planManagement/nuclearQualityPlan/{planId}/cover-word/check` | 未验证 | 存在失败或拒绝慢响应；成功场景即使通过也不能覆盖该异常场景 |
| GET | `/api/planManagement/nuclearQualityPlan/{planId}/cover-word` | 已达标 | 仅所列只读 HTTP 场景首次及连续 30 次成功响应达标；不代表 SQL 追踪、并发或所有数据规模验收 |
| GET | `/api/planManagement/nuclearQualityPlan/{planId}/upgrade/prepare` | 已达标 | 仅所列只读 HTTP 场景首次及连续 30 次成功响应达标；不代表 SQL 追踪、并发或所有数据规模验收 |
| GET | `/api/planManagement/qualityMonitorRelease/{releaseId}/export-document` | 未验证 | 调用失败或缺少有效参数、权限、记录或依赖；详见场景原始响应 |
| GET | `/api/planManagement/qualityMonitorRelease/agreement` | 未验证 | 调用失败或缺少有效参数、权限、记录或依赖；详见场景原始响应 |
| POST | `/api/planManagement/qualityMonitorRelease/packingList/parse` | 未验证 | 按用户确认不执行写操作 |
| POST | `/api/planManagement/qualityMonitorRelease/{releaseId}/packingList/initialize` | 未验证 | 按用户确认不执行写操作 |
| POST | `/api/planManagement/qualityMonitorRelease/{releaseId}/packingRows/{rowId}/photos/export` | 未验证 | 按用户确认不执行写操作 |
| POST | `/api/planManagement/qualityMonitorRelease/{releaseId}/packingRows/{rowId}/photos/upload` | 未验证 | 按用户确认不执行写操作 |
| POST | `/api/planManagement/qualityMonitorRelease/{releaseId}/packingPhotos/export` | 未验证 | 按用户确认不执行写操作 |
| GET | `/api/planManagement/qualityMonitorRelease/{releaseId}/packingRows/{rowId}/photos/{uid}/download` | 未验证 | 本轮未取得该路由合法且有代表性的成功样本 |
| POST | `/api/planManagement/witnessNotice/generate-document/prepare` | 已达标 | 仅所列只读 HTTP 场景首次及连续 30 次成功响应达标；不代表 SQL 追踪、并发或所有数据规模验收 |
| POST | `/api/planManagement/witnessNotice/generate-document` | 已达标 | 仅所列只读 HTTP 场景首次及连续 30 次成功响应达标；不代表 SQL 追踪、并发或所有数据规模验收 |
| GET | `/api/planManagement/witnessNotice/{noticeId}/reissue-prepare` | 未验证 | 本轮未取得该路由合法且有代表性的成功样本 |
| GET | `/api/planManagement/witnessNotice/{noticeId}/reissue/submitPreview` | 未验证 | 本轮未取得该路由合法且有代表性的成功样本 |
| POST | `/api/planManagement/witnessNotice/{noticeId}/reissue/submit` | 未验证 | 按用户确认不执行写操作 |
| POST | `/api/planManagement/witnessNotice/{noticeId}/reissue` | 未验证 | 按用户确认不执行写操作 |
| GET | `/api/planManagement/witnessNotice/{noticeId}/versions` | 已达标 | 仅所列只读 HTTP 场景首次及连续 30 次成功响应达标；不代表 SQL 追踪、并发或所有数据规模验收 |
| POST | `/api/planManagement/witnessNotice/{noticeId}/submitPreview` | 未验证 | 按用户确认不执行写操作 |
| POST | `/api/system/dict/type/save` | 未验证 | 按用户确认不执行写操作 |
| PUT | `/api/system/dict/type/save` | 未验证 | 按用户确认不执行写操作 |
| GET | `/api/system/hrp/config-status` | 已达标 | 仅所列只读 HTTP 场景首次及连续 30 次成功响应达标；不代表 SQL 追踪、并发或所有数据规模验收 |
| POST | `/api/system/hrp/preview` | 未验证 | 按用户确认不执行写操作 |
| POST | `/api/system/hrp/sync` | 未验证 | 按用户确认不执行写操作 |
| GET | `/api/system/page-style-setting` | 已达标 | 仅所列只读 HTTP 场景首次及连续 30 次成功响应达标；不代表 SQL 追踪、并发或所有数据规模验收 |
| PUT | `/api/system/page-style-setting` | 未验证 | 按用户确认不执行写操作 |
| DELETE | `/api/system/page-style-setting` | 未验证 | 按用户确认不执行写操作 |
| GET | `/api/system/workflow-config/post-options` | 未验证 | 仅空结果、校验拒绝或外部检查失败；没有合法代表性成功样本 |
| GET | `/api/system/workflow-config/post-users` | 未验证 | 仅空结果、校验拒绝或外部检查失败；没有合法代表性成功样本 |
| GET | `/api/workContact/dqtUpload/projectOptions` | 未验证 | 仅空结果、校验拒绝或外部检查失败；没有合法代表性成功样本 |

## 已执行场景汇总

| 方法 | 实际路径 | 场景 | 状态 | 上限ms | 样本 | 首次ms | 最大ms | P95ms |
|---|---|---|---|---|---|---|---|---|
| GET | `/api/system/hrp/config-status` | collector-outside-watch-directory | 已达标 | 1000 | 31 | 301.15 | 301.15 | 20.84 |
| GET | `/api/basicSettings/witnessTemplate/process-options` | new | 未验证 | 1000 | 1 | 14.15 | 14.15 | 14.15 |
| GET | `/api/planManagement/internalWitnessPlan/nuclear/projects` | new | 已达标 | 1000 | 31 | 81.06 | 101.54 | 99.65 |
| GET | `/api/planManagement/qualityMonitorRelease/agreement` | new | 未验证 | 1000 | 1 | 13.39 | 13.39 | 13.39 |
| GET | `/api/system/page-style-setting` | new | 已达标 | 1000 | 31 | 81.74 | 93.36 | 93.25 |
| GET | `/api/system/workflow-config/post-options` | new | 未验证 | 1000 | 1 | 94.18 | 94.18 | 94.18 |
| GET | `/api/system/workflow-config/post-users` | new | 未验证 | 1000 | 1 | 9.52 | 9.52 | 9.52 |
| GET | `/api/workContact/dqtUpload/projectOptions` | new | 未验证 | 1000 | 1 | 109.36 | 109.36 | 109.36 |
| GET | `/api/basicSettings/supervisionAgreement/list` | changed-controller | 已达标 | 1000 | 31 | 410.14 | 410.14 | 255.03 |
| GET | `/api/basicSettings/supervisionAgreement/meta` | changed-controller | 已达标 | 1000 | 31 | 130.44 | 195.67 | 130.44 |
| GET | `/api/basicSettings/supervisionAgreement/product-type-options` | changed-controller | 已达标 | 1000 | 31 | 111.13 | 111.13 | 94.68 |
| GET | `/api/basicSettings/witnessTemplate/list` | changed-controller | 已达标 | 1000 | 31 | 640.05 | 681.33 | 640.05 |
| GET | `/api/basicSettings/witnessTemplate/meta` | changed-controller | 已达标 | 1000 | 31 | 103.31 | 103.31 | 98.63 |
| GET | `/api/getCurrentUserCompanyName` | changed-controller | 已达标 | 1000 | 31 | 165.8 | 165.8 | 159.22 |
| GET | `/api/getInfo` | changed-controller | 仍不达标 | 1000 | 31 | 1624.35 | 1630.04 | 1625.39 |
| GET | `/api/getRouters` | changed-controller | 仍不达标 | 1000 | 31 | 989.73 | 1013.97 | 1011.57 |
| GET | `/api/login` | changed-controller | 未验证 | 1000 | 1 | 25.5 | 25.5 | 25.5 |
| GET | `/api/planManagement/cnncQualityPlanChange/list` | changed-controller | 已达标 | 1000 | 31 | 562.97 | 562.97 | 488.12 |
| GET | `/api/planManagement/cnncQualityPlanChange/options` | changed-controller | 已达标 | 1000 | 31 | 406.28 | 409.86 | 408.65 |
| GET | `/api/planManagement/cnncQualityPlanChange/sourcePlans` | changed-controller | 已达标 | 1000 | 31 | 174.37 | 174.37 | 158.37 |
| GET | `/api/planManagement/componentPlan/list` | changed-controller | 已达标 | 1000 | 31 | 170.36 | 170.36 | 152.14 |
| GET | `/api/planManagement/componentPlan/meta` | changed-controller | 已达标 | 1000 | 31 | 9.21 | 18.69 | 16.44 |
| GET | `/api/planManagement/componentPlan/workAreaOptions` | changed-controller | 已达标 | 1000 | 31 | 81.06 | 86.94 | 83.39 |
| GET | `/api/planManagement/internalWitnessPlan/agreement-project` | changed-controller | 未验证 | 1000 | 1 | 8.91 | 8.91 | 8.91 |
| GET | `/api/planManagement/internalWitnessPlan/agreement/jobs` | changed-controller | 已达标 | 1000 | 31 | 82.97 | 142.5 | 105.73 |
| GET | `/api/planManagement/internalWitnessPlan/agreement/records` | changed-controller | 已达标 | 1000 | 31 | 76.58 | 84.29 | 83.77 |
| GET | `/api/planManagement/internalWitnessPlan/dispatch/jobs` | changed-controller | 已达标 | 1000 | 31 | 183.35 | 220.34 | 218.91 |
| GET | `/api/planManagement/internalWitnessPlan/issue-assignee-options` | changed-controller | 未验证 | 1000 | 1 | 10.74 | 10.74 | 10.74 |
| GET | `/api/planManagement/internalWitnessPlan/job-options` | changed-controller | 已达标 | 1000 | 31 | 86.76 | 86.83 | 86.76 |
| GET | `/api/planManagement/internalWitnessPlan/list` | changed-controller | 仍不达标 | 1000 | 31 | 1573.63 | 1573.63 | 1571.49 |
| GET | `/api/planManagement/internalWitnessPlan/meta` | changed-controller | 已达标 | 1000 | 31 | 446.78 | 446.78 | 431.91 |
| GET | `/api/planManagement/internalWitnessPlan/nuclear/plans` | changed-controller | 已达标 | 1000 | 31 | 83.54 | 152.81 | 151.19 |
| GET | `/api/planManagement/internalWitnessPlan/template/component-tree` | changed-controller | 仍不达标 | 1000 | 31 | 1396.91 | 1446.02 | 1405.62 |
| GET | `/api/planManagement/internalWitnessPlan/template/process-options` | changed-controller | 未验证 | 1000 | 1 | 8.83 | 8.83 | 8.83 |
| GET | `/api/planManagement/internalWitnessPlan/template/process-options-by-component` | changed-controller | 未验证 | 1000 | 1 | 8.42 | 8.42 | 8.42 |
| GET | `/api/planManagement/internalWitnessPlan/template/product-type-options` | changed-controller | 已达标 | 1000 | 31 | 79.27 | 90.27 | 88.62 |
| GET | `/api/planManagement/internalWitnessPlan/template/witness-point-options` | changed-controller | 未验证 | 1000 | 1 | 9.26 | 9.26 | 9.26 |
| GET | `/api/planManagement/internalWitnessPlan/template/work-areas` | changed-controller | 已达标 | 1000 | 31 | 930.76 | 940.03 | 937.85 |
| GET | `/api/planManagement/nuclearQualityPlan/list` | changed-controller | 已达标 | 1000 | 31 | 643.31 | 643.31 | 625.93 |
| GET | `/api/planManagement/nuclearQualityPlan/options` | changed-controller | 已达标 | 1000 | 31 | 658.87 | 669.56 | 669.45 |
| GET | `/api/planManagement/nuclearQualityPlan/product-type-options` | changed-controller | 已达标 | 1000 | 31 | 76.85 | 86.66 | 86.08 |
| GET | `/api/planManagement/productionSchedule/list` | changed-controller | 已达标 | 1000 | 31 | 156.3 | 156.3 | 149.73 |
| GET | `/api/planManagement/productionSchedule/meta` | changed-controller | 已达标 | 1000 | 31 | 13.9 | 17.0 | 16.43 |
| GET | `/api/planManagement/productionSchedule/workAreaOptions` | changed-controller | 已达标 | 1000 | 31 | 73.54 | 82.07 | 76.82 |
| GET | `/api/planManagement/qualityMonitorRelease/list` | changed-controller | 已达标 | 1000 | 31 | 736.65 | 867.04 | 736.65 |
| GET | `/api/planManagement/qualityMonitorRelease/options` | changed-controller | 已达标 | 1000 | 31 | 948.92 | 960.45 | 959.44 |
| GET | `/api/planManagement/rca/delete-impact` | changed-controller | 未验证 | 1000 | 1 | 9.35 | 9.35 | 9.35 |
| GET | `/api/planManagement/rca/jobNoOptions` | changed-controller | 未验证 | 1000 | 1 | 19.28 | 19.28 | 19.28 |
| GET | `/api/planManagement/rca/list` | changed-controller | 已达标 | 1000 | 31 | 632.21 | 632.21 | 613.57 |
| GET | `/api/planManagement/rca/options` | changed-controller | 已达标 | 1000 | 31 | 952.03 | 959.05 | 958.83 |
| GET | `/api/planManagement/rca/productTypeOptions` | changed-controller | 已达标 | 1000 | 31 | 82.04 | 248.72 | 155.44 |
| GET | `/api/planManagement/rca/projectOptions` | changed-controller | 已达标 | 1000 | 31 | 87.91 | 157.76 | 156.9 |
| GET | `/api/planManagement/rca/sourcePlanOptions` | changed-controller | 已达标 | 1000 | 31 | 80.27 | 157.55 | 153.11 |
| GET | `/api/planManagement/rca/workContactOptions` | changed-controller | 已达标 | 1000 | 31 | 92.14 | 156.4 | 154.66 |
| GET | `/api/planManagement/witnessNotice/candidate-plans` | changed-controller | 已达标 | 1000 | 31 | 306.36 | 306.36 | 246.85 |
| GET | `/api/planManagement/witnessNotice/list` | changed-controller | 已达标 | 1000 | 31 | 908.61 | 908.61 | 725.74 |
| GET | `/api/planManagement/witnessNotice/meta` | changed-controller | 已达标 | 1000 | 31 | 950.63 | 950.63 | 945.32 |
| GET | `/api/system/business-dict/data/list` | changed-controller | 已达标 | 1000 | 31 | 162.0 | 165.96 | 164.57 |
| GET | `/api/system/dict/type/list` | changed-controller | 已达标 | 1000 | 31 | 161.26 | 161.26 | 158.34 |
| GET | `/api/system/dict/type/optionselect` | changed-controller | 已达标 | 1000 | 31 | 79.54 | 90.77 | 88.58 |
| GET | `/api/system/workflow-config/actions` | changed-controller | 已达标 | 1000 | 31 | 15.06 | 18.15 | 16.91 |
| GET | `/api/system/workflow-config/draft` | changed-controller | 未验证 | 1000 | 1 | 9.65 | 9.65 | 9.65 |
| GET | `/api/system/workflow-config/list` | changed-controller | 已达标 | 1000 | 31 | 153.22 | 162.76 | 161.84 |
| GET | `/api/system/workflow-config/meta` | changed-controller | 已达标 | 1000 | 31 | 8.68 | 27.36 | 18.91 |
| GET | `/api/workContact/dqtUpload/contactCandidates` | changed-controller | 未验证 | 1000 | 1 | 13.21 | 13.21 | 13.21 |
| GET | `/api/workContact/dqtUpload/linkJobOptions` | changed-controller | 已达标 | 1000 | 31 | 104.59 | 104.59 | 89.07 |
| GET | `/api/workContact/dqtUpload/list` | changed-controller | 已达标 | 1000 | 31 | 181.17 | 181.17 | 168.63 |
| GET | `/api/workContact/dqtUpload/options` | changed-controller | 已达标 | 1000 | 31 | 10.15 | 17.33 | 16.83 |
| GET | `/api/workContact/dqtUpload/pendingCount` | changed-controller | 已达标 | 1000 | 31 | 76.87 | 83.08 | 82.93 |
| GET | `/api/workContact/internalContact/internalPlanOptions` | changed-controller | 未验证 | 1000 | 1 | 11.33 | 11.33 | 11.33 |
| GET | `/api/workContact/internalContact/internalProjectOptions` | changed-controller | 已达标 | 1000 | 31 | 77.78 | 87.62 | 86.0 |
| GET | `/api/workContact/internalContact/list` | changed-controller | 已达标 | 1000 | 31 | 608.16 | 608.16 | 604.25 |
| GET | `/api/workContact/internalContact/meta` | changed-controller | 已达标 | 1000 | 31 | 535.96 | 600.29 | 599.95 |
| GET | `/api/basicSettings/workArea/list` | regression | 已达标 | 1000 | 31 | 180.22 | 180.22 | 167.92 |
| GET | `/api/basicSettings/workArea/user-options` | regression | 已达标 | 1000 | 31 | 174.1 | 174.1 | 169.78 |
| GET | `/api/basicSettings/workArea/work-area-options` | regression | 已达标 | 1000 | 31 | 82.22 | 86.82 | 85.19 |
| GET | `/api/common/document-template/list` | regression | 未验证 | 1000 | 1 | 10.11 | 10.11 | 10.11 |
| GET | `/api/common/preview/text` | regression | 未验证 | 1000 | 1 | 19.09 | 19.09 | 19.09 |
| GET | `/api/knowledgeBase/document/list` | regression | 已达标 | 1000 | 31 | 385.99 | 385.99 | 219.3 |
| GET | `/api/knowledgeBase/document/meta` | regression | 已达标 | 1000 | 31 | 382.18 | 382.18 | 375.17 |
| GET | `/api/knowledgeBase/document/rca-options` | regression | 已达标 | 1000 | 31 | 86.8 | 155.76 | 154.57 |
| GET | `/api/knowledgeBase/documentArchive/candidate-plans` | regression | 已达标 | 1000 | 31 | 166.46 | 166.46 | 157.94 |
| GET | `/api/knowledgeBase/documentArchive/list` | regression | 已达标 | 1000 | 31 | 241.07 | 291.83 | 291.13 |
| GET | `/api/knowledgeBase/documentArchive/meta` | regression | 已达标 | 1000 | 31 | 10.1 | 17.78 | 17.69 |
| GET | `/api/knowledgeBase/search/hot` | regression | 已达标 | 1000 | 31 | 82.81 | 88.97 | 86.19 |
| GET | `/api/planManagement/supplierWitnessPlan/importTemplate` | regression | 已达标 | 1000 | 31 | 504.96 | 504.96 | 445.87 |
| GET | `/api/planManagement/supplierWitnessPlan/list` | regression | 已达标 | 1000 | 31 | 446.35 | 446.35 | 444.56 |
| GET | `/api/planManagement/supplierWitnessPlan/meta` | regression | 已达标 | 1000 | 31 | 149.7 | 160.2 | 159.91 |
| GET | `/api/planManagement/supplierWitnessPlan/template/component-options` | regression | 已达标 | 1000 | 31 | 85.93 | 94.63 | 90.47 |
| GET | `/api/planManagement/supplierWitnessPlan/template/process-options` | regression | 未验证 | 1000 | 1 | 18.46 | 18.46 | 18.46 |
| GET | `/api/planManagement/supplierWitnessPlan/template/witness-point-options` | regression | 已达标 | 1000 | 31 | 77.6 | 89.08 | 86.8 |
| GET | `/api/statistics/board` | regression | 未验证 | 1000 | 1 | 8.64 | 8.64 | 8.64 |
| GET | `/api/statistics/board/meta` | regression | 已达标 | 1000 | 31 | 9.28 | 17.76 | 17.21 |
| GET | `/api/statistics/board/unit-details` | regression | 未验证 | 1000 | 1 | 10.66 | 10.66 | 10.66 |
| GET | `/api/statistics/board/witness-details` | regression | 未验证 | 1000 | 1 | 7.92 | 7.92 | 7.92 |
| GET | `/api/statistics/internal-witness/capabilities` | regression | 已达标 | 1000 | 31 | 7.33 | 18.98 | 17.04 |
| GET | `/api/statistics/internal-witness/details` | regression | 未验证 | 1000 | 1 | 8.72 | 8.72 | 8.72 |
| GET | `/api/statistics/internal-witness/summary` | regression | 未验证 | 1000 | 1 | 8.13 | 8.13 | 8.13 |
| GET | `/api/statistics/monthly-report/list` | regression | 未验证 | 1000 | 1 | 9.12 | 9.12 | 9.12 |
| GET | `/api/statistics/supplier-witness/capabilities` | regression | 已达标 | 1000 | 31 | 7.61 | 17.95 | 16.41 |
| GET | `/api/statistics/supplier-witness/details` | regression | 未验证 | 1000 | 1 | 9.09 | 9.09 | 9.09 |
| GET | `/api/statistics/supplier-witness/summary` | regression | 未验证 | 1000 | 1 | 9.54 | 9.54 | 9.54 |
| GET | `/api/statistics/witness/overview` | regression | 未验证 | 1000 | 1 | 8.95 | 8.95 | 8.95 |
| GET | `/api/statistics/witness/stock` | regression | 已达标 | 1000 | 31 | 292.94 | 292.94 | 280.81 |
| GET | `/api/system/auth-audit/list` | regression | 已达标 | 1000 | 31 | 155.21 | 155.21 | 152.38 |
| GET | `/api/system/auth-audit/options` | regression | 已达标 | 1000 | 31 | 7.69 | 16.72 | 16.04 |
| GET | `/api/system/business-dict/type/list` | regression | 已达标 | 1000 | 31 | 214.19 | 221.65 | 220.27 |
| GET | `/api/system/business-dict/type/ref-options` | regression | 已达标 | 1000 | 31 | 82.54 | 92.62 | 90.41 |
| GET | `/api/system/dept/list` | regression | 已达标 | 1000 | 31 | 74.68 | 84.46 | 83.16 |
| GET | `/api/system/dict/data/list` | regression | 已达标 | 1000 | 31 | 148.33 | 156.73 | 155.36 |
| GET | `/api/system/form-code/form-types` | regression | 已达标 | 1000 | 31 | 7.38 | 17.19 | 16.73 |
| GET | `/api/system/form-code/list` | regression | 已达标 | 1000 | 31 | 166.05 | 166.05 | 152.81 |
| GET | `/api/system/mail/options` | regression | 已达标 | 1000 | 31 | 479.66 | 500.54 | 499.47 |
| GET | `/api/system/mail/runtime` | regression | 已达标 | 1000 | 31 | 455.27 | 507.87 | 506.75 |
| GET | `/api/system/mail/task/list` | regression | 未验证 | 1000 | 1 | 79.98 | 79.98 | 79.98 |
| GET | `/api/system/mail/task/status-counts` | regression | 未验证 | 1000 | 1 | 78.26 | 78.26 | 78.26 |
| GET | `/api/system/mail/template/list` | regression | 已达标 | 1000 | 31 | 90.51 | 90.51 | 89.77 |
| GET | `/api/system/menu/list` | regression | 已达标 | 1000 | 31 | 95.36 | 205.91 | 95.36 |
| GET | `/api/system/menu/roleMenuTreeselect` | regression | 已达标 | 1000 | 31 | 92.33 | 125.79 | 95.67 |
| GET | `/api/system/menu/treeselect` | regression | 已达标 | 1000 | 31 | 94.4 | 97.59 | 94.85 |
| GET | `/api/system/notification-setting` | regression | 已达标 | 1000 | 31 | 236.33 | 236.33 | 230.76 |
| GET | `/api/system/notification-setting/sync/latest` | regression | 已达标 | 1000 | 31 | 75.47 | 89.09 | 85.94 |
| GET | `/api/system/role/authUser/allocatedList` | regression | 未验证 | 1000 | 1 | 86.08 | 86.08 | 86.08 |
| GET | `/api/system/role/authUser/unallocatedList` | regression | 已达标 | 1000 | 31 | 157.71 | 231.06 | 230.96 |
| GET | `/api/system/role/list` | regression | 已达标 | 1000 | 31 | 158.79 | 160.14 | 158.79 |
| GET | `/api/system/role/options` | regression | 已达标 | 1000 | 31 | 79.16 | 89.3 | 88.39 |
| GET | `/api/system/role/optionselect` | regression | 已达标 | 1000 | 31 | 89.91 | 89.91 | 88.59 |
| GET | `/api/system/table-column/defaults` | regression | 已达标 | 1000 | 31 | 166.21 | 166.21 | 94.37 |
| GET | `/api/system/table-column/preference/mine/summaries` | regression | 已达标 | 1000 | 31 | 157.76 | 157.76 | 157.4 |
| GET | `/api/system/table-column/registrations` | regression | 已达标 | 1000 | 31 | 153.88 | 155.56 | 155.37 |
| GET | `/api/system/user/` | regression | 已达标 | 1000 | 31 | 81.55 | 88.68 | 87.49 |
| GET | `/api/system/user/deptTree` | regression | 已达标 | 1000 | 31 | 77.16 | 87.42 | 86.04 |
| GET | `/api/system/user/list` | regression | 已达标 | 1000 | 31 | 231.93 | 231.93 | 231.78 |
| GET | `/api/system/user/options` | regression | 已达标 | 1000 | 31 | 152.14 | 274.52 | 157.56 |
| GET | `/api/system/user/profile` | regression | 已达标 | 1000 | 31 | 147.01 | 159.33 | 156.15 |
| GET | `/api/system/user/profile/signature` | regression | 已达标 | 1000 | 31 | 85.76 | 90.72 | 90.48 |
| GET | `/api/system/workflow-log/list` | regression | 已达标 | 1000 | 31 | 184.94 | 184.94 | 177.66 |
| GET | `/api/system/workflow-runtime/actions` | regression | 未验证 | 1000 | 1 | 8.36 | 8.36 | 8.36 |
| GET | `/api/system/workflow-task/business-notices` | regression | 已达标 | 1000 | 31 | 228.91 | 228.91 | 88.39 |
| GET | `/api/system/workflow-task/change-version` | regression | 已达标 | 1000 | 31 | 90.63 | 90.63 | 87.01 |
| GET | `/api/system/workflow-task/dynamics` | regression | 已达标 | 1000 | 31 | 133.71 | 133.71 | 100.41 |
| GET | `/api/system/workflow-task/notices` | regression | 已达标 | 1000 | 31 | 253.2 | 253.2 | 231.94 |
| GET | `/api/system/workflow-task/page` | regression | 已达标 | 1000 | 31 | 244.98 | 245.62 | 245.0 |
| GET | `/api/system/workflow-task/summary` | regression | 已达标 | 1000 | 31 | 151.31 | 162.27 | 159.55 |
| GET | `/api/system/workflow-task/workbench-meta` | regression | 已达标 | 1000 | 31 | 485.02 | 497.48 | 495.84 |
| GET | `/api/planManagement/rca/618` | changed-detail | 已达标 | 1000 | 31 | 355.63 | 355.63 | 166.69 |
| GET | `/api/planManagement/rca/618/workflowHistory` | changed-detail/workflowHistory | 已达标 | 1000 | 31 | 509.71 | 509.71 | 507.39 |
| GET | `/api/workContact/internalContact/526` | changed-detail | 已达标 | 1000 | 31 | 629.56 | 635.42 | 633.88 |
| GET | `/api/workContact/internalContact/526/workflowHistory` | changed-detail/workflowHistory | 已达标 | 1000 | 31 | 624.1 | 643.62 | 641.44 |
| GET | `/api/planManagement/nuclearQualityPlan/413` | changed-detail | 已达标 | 1000 | 31 | 242.21 | 242.21 | 226.32 |
| GET | `/api/planManagement/nuclearQualityPlan/413/workflowHistory` | changed-detail/workflowHistory | 已达标 | 1000 | 31 | 419.74 | 434.3 | 430.76 |
| GET | `/api/planManagement/nuclearQualityPlan/413/upgrade/prepare` | changed-detail/upgrade/prepare | 已达标 | 1000 | 31 | 78.56 | 102.63 | 86.21 |
| GET | `/api/planManagement/nuclearQualityPlan/413/versions` | changed-detail/versions | 未验证 | 1000 | 1 | 45002.13 | 45002.13 | 45002.13 |
| GET | `/api/planManagement/nuclearQualityPlan/list` | completed-record-selection | 未验证 | 1000 | 1 | 826.04 | 826.04 | 826.04 |
| GET | `/api/planManagement/nuclearQualityPlan/413/cover-word/check` | new-cover-preflight | 未验证 | 1000 | 1 | 4578.82 | 4578.82 | 4578.82 |
| GET | `/api/planManagement/nuclearQualityPlan/411/cover-word/check` | new-cover-preflight | 未验证 | 1000 | 1 | 357.31 | 357.31 | 357.31 |
| GET | `/api/planManagement/nuclearQualityPlan/409/cover-word/check` | new-cover-preflight | 未验证 | 1000 | 1 | 1447.78 | 1447.78 | 1447.78 |
| GET | `/api/planManagement/nuclearQualityPlan/408/cover-word/check` | new-cover-preflight | 已达标 | 2000 | 31 | 1839.33 | 1839.33 | 1619.61 |
| GET | `/api/planManagement/nuclearQualityPlan/413/cover-word` | new-or-changed-file | 未验证 | 1000 | 1 | 920.12 | 920.12 | 920.12 |
| GET | `/api/planManagement/nuclearQualityPlan/411/cover-word` | new-or-changed-file | 未验证 | 1000 | 1 | 312.54 | 312.54 | 312.54 |
| GET | `/api/planManagement/nuclearQualityPlan/409/cover-word` | new-or-changed-file | 未验证 | 1000 | 1 | 922.96 | 922.96 | 922.96 |
| GET | `/api/planManagement/nuclearQualityPlan/408/cover-word` | new-or-changed-file | 已达标 | 2000 | 31 | 1979.36 | 1979.36 | 1715.54 |
| GET | `/api/planManagement/qualityMonitorRelease/496` | changed-detail | 已达标 | 1000 | 31 | 363.04 | 363.04 | 314.17 |
| GET | `/api/planManagement/qualityMonitorRelease/496/workflowHistory` | changed-detail/workflowHistory | 已达标 | 1000 | 31 | 489.68 | 498.65 | 498.56 |
| GET | `/api/planManagement/qualityMonitorRelease/list` | completed-record-selection | 未验证 | 1000 | 1 | 209.42 | 209.42 | 209.42 |
| GET | `/api/planManagement/qualityMonitorRelease/16/export-document` | new-or-changed-file | 未验证 | 1000 | 1 | 498.74 | 498.74 | 498.74 |
| GET | `/api/planManagement/witnessNotice/3774` | changed-detail | 已达标 | 1000 | 31 | 465.93 | 465.93 | 435.1 |
| GET | `/api/planManagement/witnessNotice/3774/workflowHistory` | changed-detail/workflowHistory | 已达标 | 1000 | 31 | 489.73 | 498.62 | 498.3 |
| GET | `/api/planManagement/witnessNotice/3774/versions` | changed-detail/versions | 已达标 | 1000 | 31 | 216.68 | 224.73 | 224.0 |
| POST | `/api/planManagement/witnessNotice/generate-document/prepare` | new-document | 已达标 | 1000 | 31 | 626.16 | 626.16 | 429.51 |
| POST | `/api/planManagement/witnessNotice/generate-document` | new-document | 已达标 | 1000 | 31 | 722.64 | 722.64 | 674.08 |
| GET | `/api/planManagement/witnessNotice/list` | completed-record-selection | 未验证 | 1000 | 1 | 309.48 | 309.48 | 309.48 |
| GET | `/api/planManagement/witnessNotice/33/export-document` | new-or-changed-file | 未验证 | 1000 | 1 | 150.18 | 150.18 | 150.18 |
| GET | `/api/planManagement/witnessNotice/32/export-document` | new-or-changed-file | 未验证 | 1000 | 1 | 143.83 | 143.83 | 143.83 |
| GET | `/api/planManagement/witnessNotice/31/export-document` | new-or-changed-file | 未验证 | 1000 | 1 | 141.12 | 141.12 | 141.12 |
| GET | `/api/planManagement/witnessNotice/30/export-document` | new-or-changed-file | 未验证 | 1000 | 1 | 141.07 | 141.07 | 141.07 |
| GET | `/api/planManagement/witnessNotice/29/export-document` | new-or-changed-file | 未验证 | 1000 | 1 | 144.53 | 144.53 | 144.53 |
| GET | `/api/planManagement/internalWitnessPlan/4490` | changed-detail | 已达标 | 1000 | 31 | 438.54 | 438.54 | 392.98 |
| GET | `/api/planManagement/internalWitnessPlan/4490/workflowHistory` | changed-detail/workflowHistory | 已达标 | 1000 | 31 | 342.75 | 353.71 | 352.88 |
| GET | `/api/planManagement/cnncQualityPlanChange/33` | changed-detail | 已达标 | 1000 | 31 | 149.4 | 158.03 | 157.01 |
| GET | `/api/planManagement/cnncQualityPlanChange/33/workflowHistory` | changed-detail/workflowHistory | 已达标 | 1000 | 31 | 356.52 | 368.39 | 364.56 |
| GET | `/api/planManagement/cnncQualityPlanChange/list` | completed-record-selection | 未验证 | 1000 | 1 | 153.9 | 153.9 | 153.9 |
| GET | `/api/planManagement/componentPlan/79` | changed-detail | 已达标 | 1000 | 31 | 82.82 | 88.0 | 86.69 |
| POST | `/api/planManagement/componentPlan/detail/list` | new-readonly-detail | 已达标 | 1000 | 31 | 404.94 | 404.94 | 232.38 |
| POST | `/api/planManagement/componentPlan/detail/filter-options` | new-readonly-detail | 已达标 | 1000 | 31 | 233.69 | 233.69 | 226.71 |
| GET | `/api/planManagement/productionSchedule/120` | changed-detail | 已达标 | 1000 | 31 | 82.58 | 86.52 | 82.58 |
| POST | `/api/planManagement/productionSchedule/detail/list` | new-readonly-detail | 已达标 | 1000 | 31 | 246.19 | 246.19 | 232.83 |
| POST | `/api/planManagement/productionSchedule/detail/filter-options` | new-readonly-detail | 已达标 | 1000 | 31 | 216.38 | 227.56 | 227.35 |
| GET | `/api/basicSettings/witnessTemplate/process-options` | new-valid-product | 已达标 | 1000 | 31 | 253.43 | 253.43 | 237.68 |
| GET | `/api/planManagement/internalWitnessPlan/list` | existing-nuclear-source-selection | 未验证 | 1000 | 1 | 1464.25 | 1464.25 | 1464.25 |
| POST | `/api/planManagement/internalWitnessPlan/nuclear/preview` | new-readonly-nuclear-preview | 未验证 | 1000 | 1 | 431.9 | 431.9 | 431.9 |
| POST | `/api/planManagement/internalWitnessPlan/nuclear/preview` | new-readonly-nuclear-preview | 已达标 | 1000 | 31 | 584.76 | 584.76 | 575.62 |
| GET | `/api/planManagement/witnessNotice/list` | unqualified-record-selection | 未验证 | 1000 | 1 | 220.22 | 220.22 | 220.22 |
| GET | `/api/statistics/board` | valid-period-readonly-statistics | 已达标 | 1000 | 31 | 780.42 | 780.42 | 708.12 |
| GET | `/api/statistics/internal-witness/summary` | valid-period-readonly-statistics | 已达标 | 1000 | 31 | 286.47 | 290.1 | 289.73 |
| GET | `/api/statistics/supplier-witness/summary` | valid-period-readonly-statistics | 已达标 | 1000 | 31 | 350.14 | 362.92 | 359.94 |
| GET | `/api/statistics/witness/overview` | valid-period-readonly-statistics | 已达标 | 1000 | 31 | 419.32 | 433.09 | 427.59 |
| GET | `/api/statistics/internal-witness/details` | valid-period-readonly-statistics | 未验证 | 1000 | 1 | 287.19 | 287.19 | 287.19 |
| GET | `/api/statistics/supplier-witness/details` | valid-period-readonly-statistics | 未验证 | 1000 | 1 | 349.14 | 349.14 | 349.14 |
| GET | `/api/statistics/board/witness-details` | valid-period-readonly-statistics | 未验证 | 1000 | 1 | 421.64 | 421.64 | 421.64 |
| GET | `/api/statistics/board/unit-details` | valid-period-readonly-statistics | 已达标 | 1000 | 31 | 285.95 | 292.72 | 291.91 |
| GET | `/api/statistics/monthly-report/list` | valid-year-readonly-monthly-report | 已达标 | 1000 | 31 | 85.15 | 86.78 | 85.15 |
| POST | `/api/system/mail/runtime/check-connection` | smtp-diagnostic | 未验证 | 1000 | 1 | 10076.92 | 10076.92 | 10076.92 |
| GET | `/api/planManagement/nuclearQualityPlan/408` | cover-workload-basis | 未验证 | 1000 | 1 | 376.14 | 376.14 | 376.14 |
| GET | `/api/planManagement/nuclearQualityPlan/406` | cover-workload-basis | 未验证 | 1000 | 1 | 216.94 | 216.94 | 216.94 |
| GET | `/api/planManagement/nuclearQualityPlan/404` | cover-workload-basis | 未验证 | 1000 | 1 | 216.67 | 216.67 | 216.67 |
| GET | `/api/system/workflow-runtime/actions` | changed-runtime-nuclearQualityPlan | 已达标 | 1000 | 31 | 77.09 | 83.8 | 80.55 |
| GET | `/api/system/workflow-runtime/actions` | changed-runtime-qualityMonitorRelease | 已达标 | 1000 | 31 | 411.75 | 418.65 | 417.64 |
| GET | `/api/system/workflow-runtime/actions` | changed-runtime-rca | 已达标 | 1000 | 31 | 405.3 | 443.66 | 437.96 |
| GET | `/api/system/workflow-runtime/actions` | changed-runtime-witnessNotice | 已达标 | 1000 | 31 | 425.89 | 438.15 | 434.75 |
| GET | `/api/system/workflow-runtime/actions` | changed-runtime-internalWitnessPlan | 已达标 | 1000 | 31 | 76.05 | 88.8 | 86.82 |
| GET | `/api/system/workflow-runtime/actions` | changed-runtime-cnncQualityPlanChange | 已达标 | 1000 | 31 | 362.79 | 370.57 | 365.64 |
| GET | `/api/system/workflow-runtime/actions` | changed-runtime-workContact | 已达标 | 1000 | 31 | 287.74 | 301.0 | 298.93 |
| GET | `/api/workContact/internalContact/526/submitPreview` | changed-readonly-workcontact-submit-preview | 已达标 | 1000 | 31 | 505.63 | 515.12 | 514.08 |
| GET | `/api/planManagement/witnessNotice/3774` | document-saved-payload-selection | 未验证 | 1000 | 1 | 419.72 | 419.72 | 419.72 |
| POST | `/api/planManagement/witnessNotice/generate-document/prepare` | new-document-saved-payload | 已达标 | 1000 | 31 | 411.65 | 445.18 | 441.3 |
| POST | `/api/planManagement/witnessNotice/generate-document` | new-document-saved-payload | 已达标 | 1000 | 31 | 505.64 | 519.63 | 516.37 |
| GET | `/api/planManagement/internalWitnessPlan/nuclear/plans` | current-nuclear-source-selection | 未验证 | 1000 | 1 | 89.42 | 89.42 | 89.42 |
| GET | `/api/planManagement/internalWitnessPlan/nuclear/413/points` | current-nuclear-point-selection | 未验证 | 1000 | 1 | 295.4 | 295.4 | 295.4 |
| GET | `/api/basicSettings/supervisionAgreement/list` | matching-agreement-selection | 未验证 | 1000 | 1 | 218.06 | 218.06 | 218.06 |
| POST | `/api/planManagement/internalWitnessPlan/nuclear/preview` | new-valid-nuclear-preview | 已达标 | 1000 | 31 | 438.72 | 438.72 | 431.54 |
| GET | `/api/planManagement/qualityMonitorRelease/496` | agreement-job-selection | 未验证 | 1000 | 1 | 305.61 | 305.61 | 305.61 |
