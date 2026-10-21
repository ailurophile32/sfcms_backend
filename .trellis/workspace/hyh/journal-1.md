# Journal - hyh (Part 1)

> AI development session journal
> Started: 2026-06-23

---



## Session 1: 统计分析工单实施启动与来源核验

**Date**: 2026-09-29
**Task**: 统计分析工单实施启动与来源核验
**Branch**: `master`

### Summary

创建父任务及15个子任务，验证17条依赖；完成01/02/04/05来源核验与03/06方案准备，实际日期规则待确认，未改业务代码。

### Main Changes

# 统计分析本轮执行记录

日期：2026-09-29。用户授权：按15张本地工单实施，创建Trellis记录；不用GitHub。

## 影响范围与实际变更

| 项目/分支 | 文件范围 | 变更 |
| --- | --- | --- |
| 项目根跨仓库文档（根目录非独立Git仓库） | `docs/specs/2026-09-29-statistics-dashboard-spec.md` | 更新工单和实施授权状态，保留未决业务规则 |
| 同上 | `docs/tasks/statistics-dashboard/README.md`、`issues/*.md` | 更新15票状态和执行入口 |
| 同上 | `source-investigation.md`、`decision-proposals.md`、本文件 | 来源证据、查询草案、通过率/月报候选方案、diff与验证记录 |
| sfjzcms / master | `.trellis/tasks/09-29-statistics-dashboard/`及15个`09-29-statistics-NN-*`目录 | 父子任务、PRD、实施/检查上下文、阻塞元数据、父任务设计和清单 |
| sfjzcms / master | `.trellis/workspace/hyh/` | 使用原生会话脚本记日志，禁用自动提交 |
| sfjzcms_ui / master | 无本任务代码变更 | 只读取来源页面、数据类型及服务调用 |

本任务未修改业务代码、接口、数据库、菜单或构建配置。无新业务主表，未触发列偏好注册；不存在数据库正向/回滚SQL交付。没有执行Git提交或外部工单操作。

工作区存在其他任务的并发变更，前后两次Git状态不同；最终后端可见核电质量计划相关改动，前端为干净状态。这些变更不属于本任务，不回滚、不纳入本任务成果。后续编码前需基于当时版本复核对应接缝。

## 实际验证

- 父任务及工单01通过原生 `task.py validate`。
- 全部16个任务：15个唯一子任务、双向父子关系、17条依赖边、无环性检查通过。
- 144条实施/检查上下文引用均可解析到本地文件。
- 主代理抽查实际日期预填/回写、协议工号精确匹配、联系单行级权限、RCA保存时清空联系单ID等关键代码，调查结论有具体位置。
- 未连接数据库，未验证生产数据完整性或实际角色授权；未运行业务构建/测试。上述文档校验不等于业务功能验收。

## 真实进度与剩余工作

- 父任务进行中；01至06已形成证据或方案，等待各票业务契约收敛。
- 实际日期来源问题已提交，尚未收到决定。计划日期不能直接充当实际日期。
- 产品容量、联系单归因和RCA稳定关联存在已记录的数据来源缺口，不能假设已经具备。
- 07仍等待客户反馈；08至15按真实依赖推进，均未实现。

建议提交说明：`docs: 建立统计分析Trellis任务并记录前置来源核验`。本轮不提交，待用户批准；跨仓库文档需要按所在版本管理方式另行纳入。


### Git Commits

(No commits - planning session)

### Testing

- [OK] (Add test results)

### Status

[OK] **Completed**

### Next Steps

- None - task complete


## Session 2: 统计分析厂内链路编码与验证进度

**Date**: 2026-09-29
**Task**: 统计分析厂内链路编码与验证进度
**Branch**: `master`

### Summary

落实确认日期口径，新增统计查询、下钻页面和权限测试；运行态及构建验证仍在进行，未提交。

### Main Changes

# 统计分析本轮执行记录

日期：2026-09-29。用户授权：按15张本地工单实施，创建Trellis记录；不用GitHub。

## 影响范围与实际变更

| 项目/分支 | 文件范围 | 变更 |
| --- | --- | --- |
| 项目根跨仓库文档（根目录非独立Git仓库） | `docs/specs/2026-09-29-statistics-dashboard-spec.md` | 更新工单和实施授权状态，保留未决业务规则 |
| 同上 | `docs/tasks/statistics-dashboard/README.md`、`issues/*.md` | 更新15票状态和执行入口 |
| 同上 | `source-investigation.md`、`decision-proposals.md`、本文件 | 来源证据、查询草案、通过率/月报候选方案、diff与验证记录 |
| sfjzcms / master | `.trellis/tasks/09-29-statistics-dashboard/`及15个`09-29-statistics-NN-*`目录 | 父子任务、PRD、实施/检查上下文、阻塞元数据、父任务设计和清单 |
| sfjzcms / master | `.trellis/workspace/hyh/` | 使用原生会话脚本记日志，禁用自动提交 |
| sfjzcms_ui / master | 无本任务代码变更 | 只读取来源页面、数据类型及服务调用 |

本任务未修改业务代码、接口、数据库、菜单或构建配置。无新业务主表，未触发列偏好注册；不存在数据库正向/回滚SQL交付。没有执行Git提交或外部工单操作。

工作区存在其他任务的并发变更，前后两次Git状态不同；最终后端可见核电质量计划相关改动，前端为干净状态。这些变更不属于本任务，不回滚、不纳入本任务成果。后续编码前需基于当时版本复核对应接缝。

## 实际验证

- 父任务及工单01通过原生 `task.py validate`。
- 全部16个任务：15个唯一子任务、双向父子关系、17条依赖边、无环性检查通过。
- 144条实施/检查上下文引用均可解析到本地文件。
- 主代理抽查实际日期预填/回写、协议工号精确匹配、联系单行级权限、RCA保存时清空联系单ID等关键代码，调查结论有具体位置。
- 未连接数据库，未验证生产数据完整性或实际角色授权；未运行业务构建/测试。上述文档校验不等于业务功能验收。

## 真实进度与剩余工作

- 父任务进行中；01至06已形成证据或方案，等待各票业务契约收敛。
- 实际日期来源问题已提交，尚未收到决定。计划日期不能直接充当实际日期。
- 产品容量、联系单归因和RCA稳定关联存在已记录的数据来源缺口，不能假设已经具备。
- 07仍等待客户反馈；08至15按真实依赖推进，均未实现。

建议提交说明：`docs: 建立统计分析Trellis任务并记录前置来源核验`。本轮不提交，待用户批准；跨仓库文档需要按所在版本管理方式另行纳入。

## 2026-09-29：工单01确认与08编码
- 用户确认仅采用executionJson.executionDate，并采用有结果即统计、不要求通知关闭、冲突单列、历史实时重算、缺口不归年月的规则。
- 已新增后端SfWitnessExecutionDate、SfWitnessStatisticsRow/Mapper/Service/Controller和Mapper XML；前端Statistics页面与statistics service；菜单安装及回滚SQL（只交付脚本，未执行数据库操作）。
- 页面提供年月筛选、见证量、趋势、只读分页下钻、来源查看和日期缺口；来源权限独立检查。明细是无列设置的只读下钻子表，不是业务主台账，本轮不注册列偏好。
- 新增测试：日期解析、真实H2 Mapper聚合/分页、Controller方法安全与HTTP字段裁剪、页面交互。保留依据为用户已确认的规格Testing Decisions和工单08验收要求。
- 已验证：实际日期18例通过。首轮聚合测试3例中2通过，1例因测试JDBC更新未清理MyBatis会话缓存失败，已修正并复跑；最终结果待后续输出。
- 全量TypeScript已有其他模块错误；统计文件定向结果、生产构建、页面测试与Controller测试尚待执行输出，不能标记通过。
- 本机执行工具异常：apply_patch报“fs sandbox helper did not stop after its response”；浏览器初始化超时；命令长时间无输出。供方扩展补丁未落盘，已检查Mapper仍为厂内版本、主体枚举文件不存在，未留下半套供方代码。
- 所有变更未提交。工单08仍进行中，09及后续工单没有完成；通过率口径另已提交用户确认，未收到答复不得推定。
- 当前运行的验证会话供续查：后端48937；前端类型/构建33329；Jest64896；Biome57041。后续以最终输出更新记录。
- 建议commit（验证完成且用户审批后）：feat: 新增统计分析厂内见证量与明细下钻。


### Git Commits

(No commits - planning session)

### Testing

- [OK] (Add test results)

### Status

[OK] **Completed**

### Next Steps

- None - task complete


## Session 3: 统计分析厂内链路自动化验证通过与现场验收边界

**Date**: 2026-09-29
**Task**: 统计分析厂内链路自动化验证通过与现场验收边界
**Branch**: `master`

### Summary

(Add summary)

### Main Changes

# 统计分析本轮执行记录

日期：2026-09-29。用户授权：按15张本地工单实施，创建Trellis记录；不用GitHub。

> 下文首次建档的历史记录保留追溯；当前实现与验证状态以本文末尾最新记录为准。

## 影响范围与实际变更

| 项目/分支 | 文件范围 | 变更 |
| --- | --- | --- |
| 项目根跨仓库文档（根目录非独立Git仓库） | `docs/specs/2026-09-29-statistics-dashboard-spec.md` | 更新工单和实施授权状态，保留未决业务规则 |
| 同上 | `docs/tasks/statistics-dashboard/README.md`、`issues/*.md` | 更新15票状态和执行入口 |
| 同上 | `source-investigation.md`、`decision-proposals.md`、本文件 | 来源证据、查询草案、通过率/月报候选方案、diff与验证记录 |
| sfjzcms / master | `.trellis/tasks/09-29-statistics-dashboard/`及15个`09-29-statistics-NN-*`目录 | 父子任务、PRD、实施/检查上下文、阻塞元数据、父任务设计和清单 |
| sfjzcms / master | `.trellis/workspace/hyh/` | 使用原生会话脚本记日志，禁用自动提交 |
| sfjzcms_ui / master | 无本任务代码变更 | 只读取来源页面、数据类型及服务调用 |

本任务未修改业务代码、接口、数据库、菜单或构建配置。无新业务主表，未触发列偏好注册；不存在数据库正向/回滚SQL交付。没有执行Git提交或外部工单操作。

工作区存在其他任务的并发变更，前后两次Git状态不同；最终后端可见核电质量计划相关改动，前端为干净状态。这些变更不属于本任务，不回滚、不纳入本任务成果。后续编码前需基于当时版本复核对应接缝。

## 实际验证

- 父任务及工单01通过原生 `task.py validate`。
- 全部16个任务：15个唯一子任务、双向父子关系、17条依赖边、无环性检查通过。
- 144条实施/检查上下文引用均可解析到本地文件。
- 主代理抽查实际日期预填/回写、协议工号精确匹配、联系单行级权限、RCA保存时清空联系单ID等关键代码，调查结论有具体位置。
- 未连接数据库，未验证生产数据完整性或实际角色授权；未运行业务构建/测试。上述文档校验不等于业务功能验收。

## 真实进度与剩余工作

- 父任务进行中；01至06已形成证据或方案，等待各票业务契约收敛。
- 实际日期来源问题已提交，尚未收到决定。计划日期不能直接充当实际日期。
- 产品容量、联系单归因和RCA稳定关联存在已记录的数据来源缺口，不能假设已经具备。
- 07仍等待客户反馈；08至15按真实依赖推进，均未实现。

建议提交说明：`docs: 建立统计分析Trellis任务并记录前置来源核验`。本轮不提交，待用户批准；跨仓库文档需要按所在版本管理方式另行纳入。

## 2026-09-29：工单01确认与08编码
- 用户确认仅采用executionJson.executionDate，并采用有结果即统计、不要求通知关闭、冲突单列、历史实时重算、缺口不归年月的规则。
- 已新增后端SfWitnessExecutionDate、SfWitnessStatisticsRow/Mapper/Service/Controller和Mapper XML；前端Statistics页面与statistics service；菜单安装及回滚SQL（只交付脚本，未执行数据库操作）。
- 页面提供年月筛选、见证量、趋势、只读分页下钻、来源查看和日期缺口；来源权限独立检查。明细是无列设置的只读下钻子表，不是业务主台账，本轮不注册列偏好。
- 新增测试：日期解析、真实H2 Mapper聚合/分页、Controller方法安全与HTTP字段裁剪、页面交互。保留依据为用户已确认的规格Testing Decisions和工单08验收要求。
- 已验证：实际日期18例通过。首轮聚合测试3例中2通过，1例因测试JDBC更新未清理MyBatis会话缓存失败，已修正并复跑；最终结果待后续输出。
- 全量TypeScript已有其他模块错误；统计文件定向结果、生产构建、页面测试与Controller测试尚待执行输出，不能标记通过。
- 本机执行工具异常：apply_patch报“fs sandbox helper did not stop after its response”；浏览器初始化超时；命令长时间无输出。供方扩展补丁未落盘，已检查Mapper仍为厂内版本、主体枚举文件不存在，未留下半套供方代码。
- 所有变更未提交。工单08仍进行中，09及后续工单没有完成；通过率口径另已提交用户确认，未收到答复不得推定。
- 当前运行的验证会话供续查：后端48937；前端类型/构建33329；Jest64896；Biome57041。后续以最终输出更新记录。
- 建议commit（验证完成且用户审批后）：feat: 新增统计分析厂内见证量与明细下钻。

## 2026-09-29：已完成的编码验证与现场验收边界

- 后端 master：新增日期解析器、统计来源VO、Mapper及XML、Service、Controller、3个测试类，以及菜单正向/回滚SQL，共11个新文件；不修改既有业务表或业务流程。
- 前端 master：新增Statistics页面、局部样式、页面测试及statistics服务，共4个新文件；使用动态菜单入口、公共控件与只读下钻表，无列设置接缝。
- JDK21/Maven相关模块测试通过：日期解析18例、H2真实SQL聚合/分页3例、Controller真实方法安全与HTTP契约2例，共23例。最后一次Controller报告为2026-09-29 02:28:20，包含executionDate的ISO日期字符串断言。
- 前端生产构建通过（退出码0）。页面与既有路由权限2个测试套件、7项断言全部通过；页面测试显式等待异步状态更新。Jest有未关闭句柄警告，须与业务断言通过分开记录，不声称测试环境完全无告警。
- 定向Biome已修正测试文件格式。全量TypeScript检查最后结果另行记录；不能把Webpack成功等同于全量类型检查通过。
- 浏览器工具初始化超时，未完成真实登录态菜单/下钻验收；菜单SQL未执行，真实数据库索引、数据规模和查询性能未验收。查询契约已提供只读EXPLAIN样例。不要把H2测试冒充现场数据库验收。
- 工单01完成；08仍为in_progress，代码和上述自动化验证已有结果，待现场联调验收；09及后续工单未实现，不解除其依赖。03分母及其他前置业务决策仍待明确回复，07继续等待客户反馈。
- 无GitHub操作、无Git提交、无业务数据写入；没有删除文件或回滚其他任务的改动。
- 建议后端提交信息：feat: 新增厂内见证统计接口与权限校验。建议前端提交信息：feat: 新增统计看板与厂内见证明细下钻。等待用户批准后才提交。


### Git Commits

(No commits - planning session)

### Testing

- [OK] (Add test results)

### Status

[OK] **Completed**

### Next Steps

- None - task complete


## Session 4: 统计分析字段映射修复及最终本地验证

**Date**: 2026-09-29
**Task**: 统计分析字段映射修复及最终本地验证
**Branch**: `master`

### Summary

(Add summary)

### Main Changes

# 统计分析本轮执行记录

日期：2026-09-29。用户授权：按15张本地工单实施，创建Trellis记录；不用GitHub。

> 下文首次建档的历史记录保留追溯；当前实现与验证状态以本文末尾最新记录为准。

## 影响范围与实际变更

| 项目/分支 | 文件范围 | 变更 |
| --- | --- | --- |
| 项目根跨仓库文档（根目录非独立Git仓库） | `docs/specs/2026-09-29-statistics-dashboard-spec.md` | 更新工单和实施授权状态，保留未决业务规则 |
| 同上 | `docs/tasks/statistics-dashboard/README.md`、`issues/*.md` | 更新15票状态和执行入口 |
| 同上 | `source-investigation.md`、`decision-proposals.md`、本文件 | 来源证据、查询草案、通过率/月报候选方案、diff与验证记录 |
| sfjzcms / master | `.trellis/tasks/09-29-statistics-dashboard/`及15个`09-29-statistics-NN-*`目录 | 父子任务、PRD、实施/检查上下文、阻塞元数据、父任务设计和清单 |
| sfjzcms / master | `.trellis/workspace/hyh/` | 使用原生会话脚本记日志，禁用自动提交 |
| sfjzcms_ui / master | 无本任务代码变更 | 只读取来源页面、数据类型及服务调用 |

本任务未修改业务代码、接口、数据库、菜单或构建配置。无新业务主表，未触发列偏好注册；不存在数据库正向/回滚SQL交付。没有执行Git提交或外部工单操作。

工作区存在其他任务的并发变更，前后两次Git状态不同；最终后端可见核电质量计划相关改动，前端为干净状态。这些变更不属于本任务，不回滚、不纳入本任务成果。后续编码前需基于当时版本复核对应接缝。

## 实际验证

- 父任务及工单01通过原生 `task.py validate`。
- 全部16个任务：15个唯一子任务、双向父子关系、17条依赖边、无环性检查通过。
- 144条实施/检查上下文引用均可解析到本地文件。
- 主代理抽查实际日期预填/回写、协议工号精确匹配、联系单行级权限、RCA保存时清空联系单ID等关键代码，调查结论有具体位置。
- 未连接数据库，未验证生产数据完整性或实际角色授权；未运行业务构建/测试。上述文档校验不等于业务功能验收。

## 真实进度与剩余工作

- 父任务进行中；01至06已形成证据或方案，等待各票业务契约收敛。
- 实际日期来源问题已提交，尚未收到决定。计划日期不能直接充当实际日期。
- 产品容量、联系单归因和RCA稳定关联存在已记录的数据来源缺口，不能假设已经具备。
- 07仍等待客户反馈；08至15按真实依赖推进，均未实现。

建议提交说明：`docs: 建立统计分析Trellis任务并记录前置来源核验`。本轮不提交，待用户批准；跨仓库文档需要按所在版本管理方式另行纳入。

## 2026-09-29：工单01确认与08编码
- 用户确认仅采用executionJson.executionDate，并采用有结果即统计、不要求通知关闭、冲突单列、历史实时重算、缺口不归年月的规则。
- 已新增后端SfWitnessExecutionDate、SfWitnessStatisticsRow/Mapper/Service/Controller和Mapper XML；前端Statistics页面与statistics service；菜单安装及回滚SQL（只交付脚本，未执行数据库操作）。
- 页面提供年月筛选、见证量、趋势、只读分页下钻、来源查看和日期缺口；来源权限独立检查。明细是无列设置的只读下钻子表，不是业务主台账，本轮不注册列偏好。
- 新增测试：日期解析、真实H2 Mapper聚合/分页、Controller方法安全与HTTP字段裁剪、页面交互。保留依据为用户已确认的规格Testing Decisions和工单08验收要求。
- 已验证：实际日期18例通过。首轮聚合测试3例中2通过，1例因测试JDBC更新未清理MyBatis会话缓存失败，已修正并复跑；最终结果待后续输出。
- 全量TypeScript已有其他模块错误；统计文件定向结果、生产构建、页面测试与Controller测试尚待执行输出，不能标记通过。
- 本机执行工具异常：apply_patch报“fs sandbox helper did not stop after its response”；浏览器初始化超时；命令长时间无输出。供方扩展补丁未落盘，已检查Mapper仍为厂内版本、主体枚举文件不存在，未留下半套供方代码。
- 所有变更未提交。工单08仍进行中，09及后续工单没有完成；通过率口径另已提交用户确认，未收到答复不得推定。
- 当前运行的验证会话供续查：后端48937；前端类型/构建33329；Jest64896；Biome57041。后续以最终输出更新记录。
- 建议commit（验证完成且用户审批后）：feat: 新增统计分析厂内见证量与明细下钻。

## 2026-09-29：已完成的编码验证与现场验收边界

- 后端 master：新增日期解析器、统计来源VO、Mapper及XML、Service、Controller、3个测试类，以及菜单正向/回滚SQL，共11个新文件；不修改既有业务表或业务流程。
- 前端 master：新增Statistics页面、局部样式、页面测试及statistics服务，共4个新文件；使用动态菜单入口、公共控件与只读下钻表，无列设置接缝。
- JDK21/Maven相关模块测试通过：日期解析18例、H2真实SQL聚合/分页3例、Controller真实方法安全与HTTP契约2例，共23例。最后一次Controller报告为2026-09-29 02:28:20，包含executionDate的ISO日期字符串断言。
- 前端生产构建通过（退出码0）。页面与既有路由权限2个测试套件、7项断言全部通过；页面测试显式等待异步状态更新。Jest有未关闭句柄警告，须与业务断言通过分开记录，不声称测试环境完全无告警。
- 定向Biome已修正测试文件格式。全量TypeScript检查最后结果另行记录；不能把Webpack成功等同于全量类型检查通过。
- 浏览器工具初始化超时，未完成真实登录态菜单/下钻验收；菜单SQL未执行，真实数据库索引、数据规模和查询性能未验收。查询契约已提供只读EXPLAIN样例。不要把H2测试冒充现场数据库验收。
- 工单01完成；08仍为in_progress，代码和上述自动化验证已有结果，待现场联调验收；09及后续工单未实现，不解除其依赖。03分母及其他前置业务决策仍待明确回复，07继续等待客户反馈。
- 无GitHub操作、无Git提交、无业务数据写入；没有删除文件或回滚其他任务的改动。
- 建议后端提交信息：feat: 新增厂内见证统计接口与权限校验。建议前端提交信息：feat: 新增统计看板与厂内见证明细下钻。等待用户批准后才提交。

### 最后复核补充
- max setup后重新运行tsc：新增Statistics页面/测试及statistics服务没有类型诊断；全量检查退出码2，仍有90行其他模块诊断（包括component-tests、e2e/utils/api-client.ts、src/app.tsx等）。因此全量类型检查不能标记通过。
- 最终核对发现生产mybatis-config.xml未启用驼峰自动映射，而新聚合测试启用了该选项。正在为统计Mapper补显式resultMap，并将测试选项设为false；此前通过记录不作为这项修复的验收结果，需以修复后复跑结果为准。

### 最终本地验证结果
- 显式resultMap已补齐9个字段；测试关闭驼峰自动映射后，相关3项H2真实SQL聚合测试再次全部通过（Maven退出码0，报告晚于Mapper修改时间）。生产全局配置未改动。
- 最终有效验证：日期解析18项、接口权限/HTTP契约2项、生产一致配置下聚合3项；前端页面/路由权限7项；前端生产构建通过。新增统计文件无TypeScript诊断；全量tsc仍因其他模块错误退出2。
- 本轮没有完成浏览器真实登录态联调、菜单SQL执行和实际数据库性能验收。08继续保持待现场验收，09及后续票仍未完成。

本次业务文件清单（均为新增文件；两仓库master，未提交）：

sfjzcms：
- liangyu-system/src/main/java/com/liangyu/system/utils/SfWitnessExecutionDate.java
- liangyu-system/src/main/java/com/liangyu/system/domain/vo/SfWitnessStatisticsRow.java
- liangyu-system/src/main/java/com/liangyu/system/mapper/SfWitnessStatisticsMapper.java
- liangyu-system/src/main/java/com/liangyu/system/service/SfWitnessStatisticsService.java
- liangyu-system/src/main/resources/mapper/system/SfWitnessStatisticsMapper.xml
- liangyu-admin/src/main/java/com/liangyu/web/controller/plan/SfWitnessStatisticsController.java
- liangyu-system/src/test/java/com/liangyu/system/utils/SfWitnessExecutionDateTest.java
- liangyu-system/src/test/java/com/liangyu/system/service/SfWitnessStatisticsServiceTest.java
- liangyu-admin/src/test/java/com/liangyu/web/controller/plan/SfWitnessStatisticsControllerTest.java
- sql/sfjz_statistics_menu_upgrade.sql
- sql/sfjz_statistics_menu_rollback.sql

sfjzcms_ui：
- src/pages/Statistics/index.tsx
- src/pages/Statistics/index.less
- src/pages/Statistics/index.test.tsx
- src/services/statistics.ts

跨仓库需求、规格、任务记录和本地Trellis目录沿用本文已列范围；工作日志追加到项目规定的外部目录。未删除文件、未改动其他任务代码、未连接GitHub。


### Git Commits

(No commits - planning session)

### Testing

- [OK] (Add test results)

### Status

[OK] **Completed**

### Next Steps

- None - task complete


## Session 5: 统计双主体见证量及浏览器图文验收

**Date**: 2026-09-29
**Task**: 统计双主体见证量及浏览器图文验收
**Branch**: `master`

### Summary

01规则沿用；08/09实现及隔离验收通过：后端25项、前端8项、Chromium10组、生产构建通过，页面运行异常0。提供7张截图及图文导览；全库tsc仍有其他模块90行诊断。现场菜单/真实登录/原来源详情/MySQL性能待验收，其他业务口径与月报未完成。父子16任务、17依赖、156上下文引用校验通过。无GitHub、无提交。

### Main Changes

(Add details)

### Git Commits

(No commits - planning session)

### Testing

- [OK] (Add test results)

### Status

[OK] **Completed**

### Next Steps

- None - task complete


## Session 6: 统计看板原型对齐与真实来源核验

**Date**: 2026-09-29
**Task**: 统计看板原型对齐与真实来源核验
**Branch**: `master`

### Summary

正式三视图蓝绿看板；计划存量只读聚合；修复联系单主体筛选；27统计后端+18联系单+12前端+11浏览器通过，构建通过。新增图文验收HTML与截图。8080统计接口404，现场重启待验收；未决业务口径保留。无GitHub、无提交。

### Main Changes

# 统计看板原型对齐实施记录（2026-09-29）

## 目标与影响

用户批准将已交付的数据库快照 HTML 对齐到正式统计分析页面。前端仓库 `sfjzcms_ui`、后端仓库 `sfjzcms`，均在 `master` 工作树内实施，未提交、未连接 GitHub。

采用现有系统蓝绿配色和公共组件，三个视图固定为“总览 / 厂内见证计划 / 供方见证计划”。本次是统计展示和只读查询，不改变见证通知执行、计划结果回写或工作流。

## 数据与交互

| 展示 | 来源 | 时间范围 | 权限及边界 |
| --- | --- | --- | --- |
| 见证量 | 既有双主体统计 API，计划 + 有效见证通知实际执行日期 | 所选年月 | `statistics:list`；下钻另校验对应计划 query |
| 月度趋势 | 同一主体全年 summary / overview 的 12 月分桶 | 所选年份全年 | 点击柱形按主体、年份、该月下钻 |
| 有效计划、结果分布 | 新增 `GET /statistics/witness/stock` | 全部时间 | `statistics:list`；仅聚合，不返回记录 ID |
| 日期待核对 | 既有 summary 中的 dateIssueCount | 全部年份 | 独立 issuesOnly 下钻，不归入任何年月 |
| 工作联系单 | 原 `/workContact/internalContact/list` 的分页 total，contactScope=1/0 | 全部时间 | 原台账 list 权限与创建人/流程参与人行级可见性 |
| RCA | 原 `/planManagement/rca/list` 的分页 total | 全部时间 | 沿用原台账 list 权限与查询范围，不推测主体 |

顶部卡片的月度值从全年趋势对应月取值；全年时使用年度汇总。接口已有 month 参数的行为保持不变，页面查询年度数据来同时支撑全年趋势和月份卡片。

存量只统计 del_flag='0'，不关联通知。空结果和结果0分别为“未登记结果”“未见证”；1–4计入已登记见证结果，未知值单列，不推导通过率。

来源请求失败或无权限显示“—”；有效查询无记录才显示0。不同来源分别查询，不声称跨接口数据库快照原子一致，页面提供刷新和口径说明。

## 实际发现与修复

- 原联系单列表 SQL 只限制 contact_scope in (0,1)，传入 contactScope 没有生效。运行中的8080分别传0、1都返回17，不能累加为34。
- 已在原列表 SQL 添加可选精确 contactScope 条件，保留原行级可见性。未传该条件仍查询原全集；不改接口地址或返回体。
- 扩展原可见性 SQL 测试，覆盖两个主体、不同角色、错主体及非法主体。原 H2 测试表缺失 current_node_type，按现有生产查询补齐测试夹具字段；未修改数据库结构。
- 本地8080的统计 stock/overview 均返回404，说明该运行实例没有加载本任务统计接口；需要使用更新后的后端重新启动再验收 localhost:8000。没有把隔离联调宣称为现场验收通过。

## 本次文件范围

前端：
- `src/pages/Statistics/index.tsx`：四指标卡、三视图、年月筛选、全年趋势、结果/联系单分布、日期缺口、只读速览、数据来源说明。
- `src/pages/Statistics/index.less`：局部布局、蓝绿配色、1280适配。
- `src/services/statistics.ts`：存量查询、原台账分页总数。
- `src/pages/Statistics/index.test.tsx`：月份与年度区分、下钻、权限、失败、筛选回归。
- `scripts/verify-statistics-browser.cjs`：同步新版选择器、口径和截图验收。

后端：
- `SfWitnessResultCount.java`：计划结果分组映射。
- `SfWitnessStatisticsMapper.java/xml`：两个主体存量聚合。
- `SfWitnessStatisticsService.java`：存量及结果分布响应。
- `SfWitnessStatisticsController.java`：stock 只读入口与鉴权。
- `SfWorkContactMapper.xml`：联系单主体可选精确筛选。
- `SfWitnessStatisticsServiceTest.java`、`SfWitnessStatisticsControllerTest.java`、`SfWorkContactVisibilityMapperTest.java`：聚合、鉴权、可见性和主体筛选验证。

没有 DB DDL/DML，无数据库迁移或数据回滚操作。回退仅需还原本次代码并重新构建。统计速览与抽屉为只读辅助展示表，没有列设置、业务主表 tableName 或旧列设置回退，因此不注册业务列偏好。

## 验证记录

- JDK21 + Maven：统计相关27项通过（日期18、真实Mapper聚合5、Controller权限/HTTP4）。
- 联系单行级可见性与主体筛选18项通过。
- Jest：统计页面和动态路由12项通过。
- 页面与测试定向 Biome 通过；生产构建通过。
- 全库 tsc 仍失败，输出101行其他模块诊断；Statistics 页面、测试和 statistics service 没有类型诊断。不能声称全库类型检查通过。
- Playwright + 实际统计 Java Controller/权限/Service/Mapper + H2 样本：11组验收通过，0页面运行异常；10张正式页面状态截图及1张数据库快照原型截图。联系单、RCA及身份/菜单在此隔离验收中使用明确标注的样本，不宣称真实业务环境验收。

## 未完成范围

通过率分子/分母与越点规则、产品分类筛选、RCA主体归属、联系单月度归因、PDF月报模板仍按原决策记录待确认，不在本次强行补数。15张工单不标记整体完成。

建议提交（待审批）：
- 前端：`feat: 对齐统计看板原型并完善双主体下钻展示`
- 后端：`feat: 补充见证计划存量统计并修正联系单主体筛选`

独立只读审查代理超过约10分钟未交付结论，已停止；不把该轮描述为独立审查通过。主代理按review-checklist核对了本次范围、真实来源、服务端权限、空值/异常、软删、公共组件和只读表排除规则。


### Git Commits

(No commits - planning session)

### Testing

- [OK] (Add test results)

### Status

[OK] **Completed**

### Next Steps

- None - task complete


## Session 7: 统计联系单按主体大弹窗下钻

**Date**: 2026-09-29
**Task**: 统计联系单按主体大弹窗下钻
**Branch**: `master`

### Summary

复用原台账接口实现厂内与供方独立分页弹窗、刷新与只读追溯；页面11项和浏览器12组通过，月度规则仍待确认。

### Main Changes

# 统计分析：工作联系单主体弹窗

日期：2026-09-29。前端仓库：sfjzcms_ui，分支：master；未提交。

## 本次范围

- 总览分别提供厂内、供方联系单入口；主体页只显示本主体入口。点击后打开大弹窗，不直接跳转台账。
- 弹窗分页展示当前账号可见的全部时间联系单，支持刷新；单行“打开单据”沿用动态菜单定位和只读模式。
- 复用 `/api/workContact/internalContact/list`，`contactScope=1` 为厂内、`0` 为供方；不自行过滤当前页伪造总数。跨主体返回拒绝展示，提示更新后端。
- 列表沿用原接口权限及行级可见性；打开原单据还要求 `workContact:internalContact:query`。
- 现有字段展示为编号、工号、项目、问题主题、当前节点、当前办理人、流程状态。截图中的责任部门、流程部门、反馈结果没有对应独立列表字段，不混用字段编造。
- 全部时间口径保持不变；月份归因待原决策，不套用见证执行日期。

## Diff 范围

| 文件 | 变更 |
| --- | --- |
| src/pages/Statistics/index.tsx | 主体联系单弹窗、分页、权限和错误状态、只读来源入口 |
| src/pages/Statistics/index.less | 弹窗说明与刷新工具栏布局 |
| src/services/statistics.ts | 主体分页查询及返回主体校验 |
| src/pages/Statistics/index.test.tsx | 主体、分页、跳转、失败恢复、权限和请求参数回归 |
| scripts/verify-statistics-browser.cjs | 联系单隔离样本、弹窗操作与列宽断言、截图 |

不改变路由、菜单、公开接口、数据库或业务流程。本次表格为统计弹窗只读辅助表，复用 MyCommonTable/MyCommonModal/MyPagination，没有列设置、tableName 或编辑能力，不进入业务主表列偏好注册。保留工作区其他任务修改。

## 验证与证据

- 页面与测试 Biome、脚本语法检查通过；生产构建通过。
- Jest 定向测试 11 项通过。
- Playwright 隔离验收 12 组通过，0 页面运行异常。厂内 21 条（20+1）、供方 2 条为验收样本；已验证两个主体页和总览入口、列表分页、行操作URL、失败清空与重试、无权限禁用、操作按钮及流程状态无遮挡。
- TypeScript 全库检查仍有其他模块 62 条诊断，本次统计页、测试及统计 service 无诊断；不声称全库检查通过。
- [图文验收页面](../../docs/acceptance/statistics-dashboard/redesign/index.html#contacts)。截图为生产构建的隔离样本，正式页面调用原业务接口，未写死样本。
- 本次未改后端业务代码。上次检查 localhost:8080 未加载新统计接口，真实业务环境更新与验收仍待完成，不能以隔离验证代替。

建议提交：`feat: 统计看板增加厂内与供方联系单明细弹窗`（等待用户审批，不自动提交）。


### Git Commits

(No commits - planning session)

### Testing

- [OK] (Add test results)

### Status

[OK] **Completed**

### Next Steps

- None - task complete
