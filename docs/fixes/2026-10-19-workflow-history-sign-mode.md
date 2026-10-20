# 流程记录会签模式标签修复

## 范围与根因

- 后端仓库：`sfjzcms`，分支 `master`，基线 `5acae94`。
- 前端仓库：`sfjzcms_ui`，分支 `master`，仅新增验收截图，无前端源码改动。
- 根因：历史任务按轮次和任务 ID 倒序返回。协填、抄送任务的 `sign_mode=0` 可能先于真实会签任务，原历史组装直接取第一条任务的模式，导致整轮显示为或签。
- 已确认同类接缝：RCA、核电质量计划、中核质量计划变更单、见证通知、质量监督放行、工作联系单。

## 实现与本次 diff

新增 `liangyu-system/src/main/java/com/liangyu/system/utils/WorkflowHistoryRoundSupport.java`，历史轮次模式优先取实例冻结节点配置：按稳定 `nodeCode` 匹配；缺少编码的旧记录按节点索引匹配；快照缺失、无法解析、无匹配节点或模式无效时，取本轮真实办理任务的有效模式；无有效来源则保持旧值。

以下六个服务的 `selectWorkflowHistory` 在分组后调用同一修正逻辑：

- `SfRcaReportServiceImpl.java`
- `SfNuclearQualityPlanServiceImpl.java`
- `SfCnncQualityPlanChangeServiceImpl.java`
- `SfWitnessNoticeServiceImpl.java`
- `SfQualityMonitorReleaseServiceImpl.java`
- `SfWorkContactServiceImpl.java`

仅修正返回轮次的 `signMode`，不修改原始任务、任务排序、人员、权限、状态、办理时间和日志。不修改数据库结构或数据，不改变公开接口结构及流程推进规则。

## 验证

1. 修复前真实接口：`RCA-GEN-014` 的第 2 轮返回 `signMode=0`，期望为 1，断言失败。
2. 临时服务级回归 10 例：修复前 8 例失败；修复后 10 例全部通过。覆盖组织原因分析和责任措施协填、办理/协填顺序、或签、冻结配置优先、缺失/无效快照、无匹配节点及非法模式。
3. 原有 `WorkflowFormDiffTest` 的 6 例全部通过；合计 16 例通过。
4. 真实接口复验：`RCA-GEN-014` 第 2 轮返回会签，5 条办理/协填记录及 4 条提交字段差异保留；进行中 `RCA-GEN-003` 返回会签；原有 `RCA-GEN-012` 仍为或签。
5. 浏览器只读打开 `RCA-GEN-003`，流程记录显示“会签／进行中”，两名协填人员与当前节点办理人均保留。
6. `git diff --check` 通过；临时测试源码、对应 class 及报告已清理，清理后编译通过，未删除原有测试或用户文件。

命令：

```powershell
mvn -pl liangyu-system -am "-Dtest=SfRcaWorkflowHistorySignModeTempTest,WorkflowFormDiffTest" "-Dsurefire.failIfNoSpecifiedTests=false" test
mvn -pl liangyu-system -am -DskipTests compile
```

环境：JDK 21.0.10、Maven 3.9.15、Spring Boot 4.0.6。Mockito 测试在允许 Java Agent 附加的环境执行；普通沙箱中存在 Windows 命名管道附加限制。

## 交付与边界

- 验收截图：前端 `docs/evidence/2026-10-19-workflow-sign-mode-fix/01-countersign-label-fixed.jpg`。
- 注释门禁：新增类、公共方法和历史数据兼容分支均说明职责、输入输出与约束。
- 审查结论：本次修复未发现 BLOCKER、WARN；六个接缝已统一接入。真实浏览器验收覆盖 RCA，其余接缝完成静态检查和模块编译，未逐个运行完整业务流程。
- 未重新执行前端全量类型检查，因为前端源码未变；此前存在的全量类型错误不在本次修复范围。
- 未提交。建议后端提交信息：`fix(流程记录): 按实例快照显示会签模式`。本任务以外已有字典、统计及 Trellis 工作区修改不应纳入该提交。
