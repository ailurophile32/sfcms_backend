# JS 第三批：PDF 第 1—13 条逐项追踪

## 本批结果

本批没有新增漏洞代码修复，也没有关闭任何 JS 告警。按原 PDF 顺序追踪第 1—13 条，核对了报告位置、原始扫描源码快照、当前行和直接数据来源；13 条位置均一致。当前证据不足以指定需要移除或外置的固定敏感值，因此保持“待整改”，不能将本次核验或业务测试通过写成整改完成。

PDF 的该分类标为“用户创建”，每项正文仅列位置、提交者和在线结果，没有敏感值高亮、命中表达式、数据流或修复建议。PDF 无嵌入的规则附件。本批从 PDF 链接注释读取完整在线地址重新访问：默认连接超时，直连域名解析失败。未记录地址、凭据或登录令牌值。

前后端均为 `Pgsql` 分支；后端 HEAD `f143997072abe119b6c69f18bb24b3ca41131229`，前端 HEAD `4f13cf1b53f267c361c28527e870ee7ed82e7ee3`。本批开始时已有的 YAML、测试、源码改动和未跟踪制品均纳入保护基线，不沿用上一批摘要覆盖本批开始前的变化。

## PDF 对应、源码及数据来源

以下路径相对前端仓库 `sfjzcms_ui`。所有条目的源码修改均为“无”，复扫状态均为“未复扫，未关闭”。下列事实不代替客户对告警的判定。

| PDF 编号 / 页 | 报告位置（当前行一致） | 已追踪事实及必要证据 |
| --- | --- | --- |
| 1 / P25 | `src/services/basicSettings/witnessTemplate.ts:69` | `addWitnessTemplate` 的参数类型为 `API.BasicSettings.WitnessTemplate`；72—79 行将调用方 `params` 作为请求体。页面 `src/pages/BasicSettings/WitnessTemplate/index.tsx:290` 起传入表单 `fields`。 |
| 2 / P25 | `src/pages/BasicSettings/SupervisionAgreement/index.tsx:29` | 导入 `cloneBasicSettingsColumns`，101 行用于共享列定义。定义文件 `src/component/tableColumnPreference/definitions/basicSettings.ts:341` 仅克隆列对象。 |
| 3 / P25 | `src/pages/BasicSettings/WorkArea/columns.tsx:11` | 同一列克隆函数；34 行传入工区表格列定义，内容为列名、字段、宽度、顺序等。 |
| 4 / P25 | `src/pages/BasicSettings/WorkArea/useWorkAreaPage.ts:126` | `openDrawer` 的记录参数类型及默认空对象；134—140 行按所选记录读取详情后转换为表单数据。类型定义位于 `src/types/basicSettings/work-area.d.ts:10`。 |
| 5 / P26 | `src/pages/BasicSettings/WorkArea/useWorkAreaPage.ts:165` | 请求体来自 `record` 与表单 `values`；按新增/复制模式处理主键后调用新增或更新接口。 |
| 6 / P26 | `src/services/basicSettings/supervisionAgreement.ts:66` | `addSupervisionAgreement` 的参数类型；69—76 行将调用方参数传作请求体，业务字段定义位于 `src/types/basicSettings/supervision-agreement.d.ts:10`。 |
| 7 / P26 | `src/pages/BasicSettings/SupervisionAgreement/exportAdapter.ts:32` | `listQuery` 返回类型；33—64 行从表格输入中提取允许的筛选及排序字段。 |
| 8 / P26 | `src/component/tableColumnPreference/registry.ts:376` | 将工区列定义转换为注册清单；转换函数位于 `definitions/basicSettings.ts:348`，仅映射列元数据。 |
| 9 / P27 | `src/pages/PlanManagement/Rca/index.tsx:352` | 比较运行时 `record.canEditBasic` 布尔权限字段；类型定义 `src/types/planManagement/rca.d.ts:178`。现有记录由详情接口取得，新建记录按运行时 `canAdd` 赋值。 |
| 10 / P27 | `src/services/basicSettings/supervisionAgreement.ts:56` | 详情请求的泛型类型；请求使用同源相对接口，记录 ID 来自参数，没有在该调用中配置第三方认证值。 |
| 11 / P27 | `src/services/basicSettings/supervisionAgreement.ts:144` | 当前视图导出请求的参数类型；请求体来自导出适配器中的当前筛选、选择范围和列快照。 |
| 12 / P27 | `src/services/basicSettings/workArea.ts:43` | `addWorkAreaStaff` 参数类型；页面表单数据作为 POST 请求体传入。 |
| 13 / P28 | `src/services/basicSettings/workArea.ts:57` | `updateWorkAreaStaff` 参数类型；页面表单数据作为 PUT 请求体传入。 |

## 可以实施的修复边界

用户定义的固定 API 密钥、数据库密码、认证令牌、加密密钥及内部 URL 均继续作为检查对象。当前 13 条的数据来源中，尚未定位与告警对应的固定敏感值；不将类型注解改成环境配置，不把列设置移入凭据配置，不将权限字段设为固定值，也不删除鉴权。

继续针对性实改所需的最小补充是：任意一条（优先第 1 条）的扫描详情，包含高亮表达式/匹配范围、规则说明及相关数据流。现有 PDF 编号、源码快照和行号已齐备，无需再重复补充源码版本。若详情指向上游固定秘密，则追到真实赋值处，使用现有后端配置绑定、由部署运行环境注入，前端仅调用已有受鉴权接口；用户登录令牌保持运行时来源。

本批证据可直接交客户扫描负责人核对；没有将条目标为误报或申请忽略规则。当前不能承诺通过该自定义规则复扫。

## 实际验证

- 13/13 条：PDF 原编号/位置、原扫描快照文件摘要、当前行匹配通过。
- 只读追踪已核对类型声明、列转换实现、表单构造、请求体来源及权限字段来源；主代理抽查关键调用点。
- 聚焦执行已有 5 个 Jest 套件：5 个套件、19 个用例通过，退出码 0，耗时 211.799 秒。测试输出在初始化后延迟返回，以最终完成结果为准。命令如下。
- 文件摘要保护核对：后端原有 1542 个文件中，仅本批计划的 3 份任务记录变化，其余 1539 个内容一致；前端原有 1529 个文件内容全部一致。两个仓库分支和 HEAD 保持，没有额外源码、配置或制品变更。

```powershell
.\node_modules\.bin\jest.cmd src/services/basicSettings/witnessTemplate.test.ts src/services/basicSettings/supervisionAgreement.test.ts src/component/tableColumnPreference/basicSettings.test.ts src/pages/BasicSettings/SupervisionAgreement/exportAdapter.test.ts src/pages/BasicSettings/WorkArea/adapters.test.ts --runInBand
```

上述测试覆盖模块请求/导出契约、列注册和工区数据适配，不覆盖 Xcheck 检测规则，不代表 13 条安全告警通过；RCA 权限链路本批为只读追踪，未做运行验收。

未执行前后端构建、Maven、浏览器验收或客户复扫。Jest 使用项目原 Umi 测试初始化，不生成生产包。不修改用户登录令牌、路由、权限、菜单、接口、数据库及部署配置，无新增环境变量或生产凭据切换。

## 可审阅差异

仅新增本报告及 `batch3-js-validation.json`，并在 `js-hardcoding-ledger.csv`、`customer-remediation-ledger.csv`、`implement.md` 追加或更新第 1—13 条本批证据。源码修改数为 0。前端无新增 diff；后端只有任务记录变更，不改已有业务及安全补丁。

建议文档提交说明：`补充JS告警前十三项的数据来源与整改阻塞证据`。未提交、未推送、未部署。
