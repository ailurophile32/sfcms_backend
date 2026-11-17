# 验证记录：厂内核电质量计划最新可见版本

日期：2026-11-17；前后端均在原 `Pgsql` 分支。只修改后端 Mapper、现有正式回归测试和规范；前端只增加主任务记录，保留任务前已有改动。

## 实现

- 在共享列表 SQL 中，厂内按同系列不存在更晚可见版本的条件选择记录，再应用业务筛选与排序。原生 COUNT 和导出直接复用。
- 新版草稿只对创建人可见，其他人返回最近非草稿版的真实 ID 和数据；不修改历史标记或升版资格。
- 供方查询仍按物理链尾，直接草稿读取与下游来源校验不变。无 API、表结构或历史数据变更。

## 先复现、再修复

新增回归先运行于旧 SQL：7 项中原测试通过，新增场景出现 4 项断言失败和 2 项导出错误，均对应他人无法获得旧版，Maven 退出码 1。修复后原命令涉及的测试全部通过。

最终命令（后端根目录，JDK 21.0.11 / Maven 3.9.9）：

```powershell
& 'D:\developeTools\apache-maven-3.9.9\bin\mvn.cmd' -pl liangyu-admin -am '-Dtest=SfNuclearQualityPlanDraftVisibilityMapperTest,SfNuclearQualityPlanDraftVisibilityServiceTest,SfNuclearQualityPlanCurrentViewExportServiceTest,SfInternalWitnessNuclearRevisionMapperTest,SupplierNuclearQualityPlanServiceTest,*NuclearQualityPlan*ControllerTest' '-Dsurefire.failIfNoSpecifiedTests=false' test '-Dstyle.color=never'
```

| 实际执行测试类 | 通过数量 |
| --- | ---: |
| SfNuclearQualityPlanDraftVisibilityMapperTest | 7 |
| SfNuclearQualityPlanDraftVisibilityServiceTest | 8 |
| SfNuclearQualityPlanCurrentViewExportServiceTest | 29 |
| SfInternalWitnessNuclearRevisionMapperTest | 1 |
| SupplierNuclearQualityPlanServiceTest | 4 |
| 合计 | 49 |

结果：`BUILD SUCCESS`，Maven 退出码 0，49 项通过、0 失败、0 错误、0 跳过，耗时 9.919 秒。当前仓库没有匹配命令中 `*NuclearQualityPlan*ControllerTest` 的专属 Controller 测试，该模式未执行用例，不计入数量；Controller 与 API 未改动。

## 覆盖

- 两种模板、独立草稿、稳定用户 ID 与兼容用户名入口、管理员无草稿例外。
- B 草稿按创建人/其他人选择 B/A，提交和审批后选择 B，退回首节点恢复 B/A，换创建人连续升版选择 C/B。
- 返回旧版的真实内容、状态、ID、历史标记和禁止再升版，历史摘要可查。
- 筛选与搜索不翻出旧版，按实际展示版排序；原生 COUNT 和 PageHelper 三页查询一致，隐藏版本不计入总数。
- 真实 Service + Mapper 导出 Excel：创建人导出 B、其他人导出 A，所选 A 成功，夹带他人草稿和状态变化后的失效旧 ID 整体拒绝。
- 他人草稿详情及子资源仍拒绝，逻辑删除和归属缺失不外露；供方分支、既有草稿读权限、旧版流程和下游来源测试通过。

## 进程与未验证项

- 未启动应用、前端开发服务、浏览器或业务数据库连接。测试仅使用 H2 内存库及现有 PostgreSQL JSON 版次表达式的测试适配器。
- 首轮 Maven JVM PID 38584（父 PID 39644），用途为新增 Mapper 回归复现；命令正常退出后确认 PID 已不存在。最终测试约 10 秒结束，未采集到该轮 JVM PID；结束后确认没有本任务 Maven/Surefire 残留。所有用户/IDE Java 进程均保留。
- 本次不验证实际环境 PostgreSQL 查询计划、接口性能、部署结果或浏览器表现，不宣称这些项目通过。
- 正式回归保留于现有测试文件；临时完整测试日志在提取结果后清理。本记录及 Surefire 产物保留验证结论。

建议后端 commit message：`修复厂内核电升版草稿遮蔽旧版台账`。前端仅主任务文档，无业务代码提交建议。

## 追加浏览器实测（用户后续明确要求）

前述“未做浏览器验收”为首次自动化交付阶段边界。用户随后提供核电T1/T2，要求通过浏览器插件验收：本机原开发后端 PID 24640 按既有 `.reloadtrigger` 配置热重载后，T1 看 B 草稿、T2 看 A 已完成及 A 详情、B 提交后 T2 看 B 待工艺编制、独立中核草稿对他人隐藏，均已通过页面实测。

历史版本弹窗为空已独立记录，浏览器下载未获得完成事件，首节点回退因现有 UI/流程动作不可用未执行；不将这些项目计为浏览器通过。测试 B 版 421 保留待工艺编制，原 A 版 419 正文和完成状态保留。未新增服务或手工修改业务数据库。

完整场景、截图及遗留项以[前端主任务的浏览器验收记录](../../../../sfjzcms_ui/.scratch/nuclear-plan-draft-version-visibility/UI-ACCEPTANCE.md)为唯一来源。本轮没有追加业务代码修改，前述 49 项自动化结果保持有效。

## 追加历史分页修复（2026-11-17）

已按用户后续要求修复历史弹窗持续加载。Controller 保留读取权限校验，将分页参数交给 Service；Service 先完成来源检查，再开启分页。Mapper 增加专用 COUNT、固定排序分支及共享历史范围片段，保留非分页兼容方法。无数据库、外部 API 或前端业务代码变更。

执行命令（后端根目录）：

```powershell
& 'D:\developeTools\apache-maven-3.9.9\bin\mvn.cmd' -pl liangyu-admin -am '-Dtest=SfNuclearQualityPlanDraftVisibilityMapperTest,SfNuclearQualityPlanDraftVisibilityServiceTest,SfNuclearQualityPlanCurrentViewExportServiceTest,SupplierNuclearQualityPlanServiceTest' '-Dsurefire.failIfNoSpecifiedTests=false' test '-Dstyle.color=never'
```

2026-11-17 12:39:38 完成，`BUILD SUCCESS`，退出码 0。Mapper 9、草稿 Service 8、当前视图 Excel 导出 29、供方 4，合计 **50 项通过、0 失败、0 错误、0 跳过**；reactor 编译成功。本轮未重跑下游来源测试，其上一轮 1 项通过记录保持有效，不重复计入 50 项。

新增正式测试在既有 `SfNuclearQualityPlanDraftVisibilityMapperTest` 中，针对广核和中核执行真实 Service + Mapper + PageHelper：历史两条时第二页只返回一条且总数为 2；版次双向排序正确；四类排序映射和非法排序回退正确；来源不存在在分页前失败且不遗留 PageHelper 上下文。COUNT 不包含 JSON 版次投影。

浏览器修复和首节点回退、回退后 T1/T2 的 B/A 隔离、重新提交后 T2 回到 B 均实测通过；导出点击及 Excel Blob 响应确认，但未取得插件实际下载文件，仍未完成该项浏览器验收。详细业务结论与证据仍以[前端主验收记录](../../../../sfjzcms_ui/.scratch/nuclear-plan-draft-version-visibility/UI-ACCEPTANCE.md)为唯一来源。

原开发 PID 24640 的 4 个旧请求无法通过热重载清除，核实项目/端口后只替换该服务为隐藏 PID 38244；保持开发服务运行，前端 PID 30156 未动。线程复查 SQL 解析器及核电 Controller 活跃请求均为 0；无本任务 Maven/Surefire 残留。详见 [process.json](runtime-history/process.json)，停止替代服务：`Stop-Process -Id 38244`。

建议后端 commit message：`修复核电历史版本分页阻塞并补齐回归`；前端只有验收及问题记录。未提交或推送。
