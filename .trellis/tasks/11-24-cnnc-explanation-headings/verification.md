# 中核说明页导入兼容验证

## 修改与归属

- 后端 `NuclearQualityPlanWordContent.java`：以“质量计划编制实施说明”定位正文；DOCX 按段落、表格与嵌套单元格原顺序读取，DOC 使用同一标题规则并统一软换行/分页分隔；标题兼容数字、中文、全角、罗马、圆圈、字母、括号、常见标点与空白，支持标题内换行和同行正文。预编译标题模式；表格边界检查只读取当前位置至后两行，避免随行号重复扫描整个前缀。
- 在升版记录、质量计划表格/明细表、流程图及明确表头处停止；重复页标题和章节保留此前正文；缺项与空白不伪造。广核原 `sections` 逻辑未改。
- 新增正式回归 `CnncExplanationImportTest.java`；在后端契约仅补充中核说明导入段落。契约文件及 Service/Mapper/Word 导出工具的其它并行改动保留，不属于本任务。
- 前端本轮无代码修改；既有见证日期任务的四个跟踪文件保持原状。复用 `sf_nuclear_quality_plan.form_json.ddpExplanation` 七个 key，不改表、权限、URL 或接口形状。

## 验证结果

首次新增测试在旧实现上运行：33 项中 7 项通过、22 项断言失败、4 项错误（解析结果为空），见 `red-tests.log`。真实徐大堡文件只解析出 1 项，确认旧缺陷及测试有效。

最终稳定版本的 Maven 编译及测试通过，见 `acceptance-tests.log`：65 项中 64 项通过、1 项跳过、0 失败/错误。新增中核回归 50 项全部实际执行，没有跳过。

| 要求 | 已执行证据 |
| --- | --- |
| 编号及分隔符兼容 | `separatesAllSevenSectionsWithDifferentNumbering` 的 33 个参数，含纯标题、手写/全角/中文/罗马/圆圈/字母编号、层级编号、括号、项目符号等 |
| 同行正文与条款原文 | `acceptsInlineContentAndPreservesSubclauses` 的 4 个分隔符参数；保留正文 7.1 条款 |
| 空白、制表符、不可见间隔与标题换行 | `acceptsSpacedAndWrappedTitlesWithoutRewritingBody`；DOC 另覆盖 CR、垂直制表软换行、分页符及 Unicode 行/段分隔的 5 个参数 |
| 总标题与正文边界 | `ignoresContentsAndCoverBeforeTheExplanationTitle` 排除前置内容并在升版记录处停止；混合表格测试验证无标题工序表头截断 |
| 表格布局 | 普通正文/表格混合、标题和内容全在单元格、嵌套表格、说明与后续工序在同一张表格的回归 |
| 内容完整性与空值 | 重复页标题及章节续文不覆盖旧段落；正文中的“见证要求应……”不当作标题；空章节/占位线不生成内容；原有无总标题测试通过 |
| 两个原文件与调用方 | `originalSamplesPopulateSevenFieldsThroughFactoryAndSupplierService` 直接读取 `D:/liangyu/中核模板.docx` 与 `D:/liangyu/Q0.933.0413徐大堡3号机组发电机转子加工质量计划.docx`，厂内/供方 Service 四次导入均得到七项，检查合同号、范围、参与方、通知要求、R点与版本说明；供方两次原件预览结果一致 |
| 相关旧路径 | 广核说明单元格、类型防混、说明页必填与供方确认草稿携带说明字段的既有测试通过 |

唯一跳过项为既有 `NuclearQualityPlanWordContentTest.actualTemplatesFillFactoryAndSupplierImports`：缺少该测试约定的外部 `nuclear.import.templates` 目录，不是本次两个用户原文件的测试。另一轮额外执行的 `SupplierNuclearQualityPlanImportTest` 同样因未提供 `supplier.fixture.dir` 跳过，未作为通过证据。

前端 `importContent.test.ts`、`ddp.test.ts` 共 6 项通过，见 `frontend-tests.log`；覆盖说明字段合并、空项保留和字段校验接缝。未改前端 UI、class 或样式；本轮无可见控件样式变更。

最终命令：

```powershell
# 后端根目录
mvn.cmd -pl liangyu-system -am "-Dtest=CnncExplanationImportTest,NuclearQualityPlanWordContentTest,SupplierNuclearPlanImportServiceTest,NuclearQualityPlanDdpTest" "-Dsurefire.failIfNoSpecifiedTests=false" "-Dnuclear.import.samples=D:/liangyu" test

# 前端根目录
.\node_modules\.bin\jest.cmd src/pages/PlanManagement/NuclearQualityPlan/importContent.test.ts src/pages/PlanManagement/NuclearQualityPlan/ddp.test.ts --runInBand --forceExit
```

JDK21.0.11、Maven3.9.9、Spring Boot4.0.6、POI4.1.2；无新增依赖。`git diff --check` 通过。注释门禁：已检查，说明了顺序读取、DOC偏移、正文边界、重复章节和标题匹配约束。

## 进程与未覆盖项

- 未启动应用服务、浏览器或数据库连接。测试使用内存 Word、MockMultipartFile 与未连接数据库的 Service；没有写业务数据，也未改用户两个 Word 原件。
- 已登记的 Maven PID 30604、33624 和父包装进程 39228、36096 均确认退出；命令见 `test-processes.json`、`acceptance-processes.json`。其余同步测试命令正常返回，无保留应用进程；IDE既有JVM未操作。
- 未做浏览器验收、真实授权 HTTP 接口性能验收、生产打包或部署；Service 导入回归不能替代真实 HTTP 性能样本，不宣称接口性能达标。
- 后端更新并重启后重新导入才会采用新解析；历史已保存的说明数据不会自动重算。未新建分支、worktree、提交、推送或 PR。

后端建议提交说明：`优化中核质量计划说明页正文定位与多格式标题拆分`。前端本任务无提交内容。
