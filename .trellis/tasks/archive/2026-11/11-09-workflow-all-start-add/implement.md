# 实施与验证

- [完成] 用户确认统一方案，核对两仓库已有文件和权限调用链。
- [完成] 公共引擎、实时新增权限查询、业务入口一致性。
- [完成] 七类页面取数审查、配置说明与前端回归。
- [完成] 后端参数化权限测试、真实 Mapper 查询测试、前端聚焦测试与编译检查。
- [完成] 更新流程契约、最终独立复核与验证结果。

环境：本地 JDK 21.0.10，Maven 3.9.15；项目 Spring Boot 4.0.6、编译 release 21。保留用户原有后端 operations 目录、SQL 审计文件及前端 dist.tar.gz。

## 实现结果

- 七类业务共用 `isFirstNodeStarter`：核电质量计划、工作联系单、质量监装放行、意见整改单、见证通知、厂内见证计划、中核质量计划变更。
- `SysUserMapper.hasWorkflowStartAddPermission` 实时查询有效用户、角色、业务菜单及新增按钮授权，支持系统管理员；不新增表、字段或修改授权数据。
- 草稿、预览、运行时动作、正式提交和预创建首轮实例使用相同新增资格。列表预创建实例另查全部有效待办，避免把仅含本人任务的列表快照误当作“没有待办”。
- 指定办理人、后续节点、已有任务及退回后的新轮次保留原授权。电气通来源继续校验来源处理权限；首节点为所有人时还需工作联系单新增权限。
- 前端四个页面（中核变更、质量监装放行、意见整改单、工作联系单）新建/复制或来源创建时重新读取后端权限，并共用 `useFreshWorkflowOptions` 丢弃迟到响应。核电计划、见证通知、厂内计划原有入口已有新鲜权限读取，未作无关改动。
- 意见整改单不再把 `canAdd` 直接写成 `canOperate`；补齐 options 的现有响应字段类型。流程配置增加“所有人”的发起权限说明。
- 更新唯一流程契约 `.trellis/spec/backend/api-workflow-contracts.md`，接口路径和数据库结构保持不变。

## 验证结果（2026-11-09）

1. 后端编译：`mvn.cmd -pl liangyu-admin -am -DskipTests compile -q` 通过。
2. 后端定向回归：296 项，295 通过，1 个原有失败。公共流程引擎 66 项、真实 Mapper SQL 9 项全部通过，覆盖七业务隔离、仅新增授权、撤权、停用身份/菜单、管理员、预创建实例、他人待办及退回首节点。
3. 原有后端失败：`SfInternalWitnessAgreementPointOptionsTest.mapsCurrentAndLegacyWorkflowNodesToPublicPlanStatuses` 预期 `[0,2,3,4,5,7]`，当前未修改枚举包含 `8`（见证不合格请重发通知单）。未修改该枚举或测试以掩盖失败。
4. 前端聚焦 Jest：权限刷新 hook、工作联系单规则、中核变更行操作三组通过。连同静态规范组共 106 项，102 通过、4 项规范基线失败。内存覆盖 Git HEAD 后重跑规范扫描，当前和基线均 18 处命中，本次未新增；未改规范基线。
5. 前端 TypeScript 全量检查未通过；通过 CompilerHost 在内存中对比本次文件修改前后，Git 基线与当前均为 68 条诊断，本次新增诊断为 0。没有撤销工作区文件进行比较。
6. 触达文件 Biome lint 无错误；中核变更保留一处原有 `MyCommonSpace` 未使用 import 警告。`git diff --check` 通过。

后端测试命令：

```powershell
mvn.cmd -pl liangyu-system -am '-Dtest=SysWorkflowStartPermissionMapperTest,SysWorkflowCommunicateRuntimeActionTest,SfWorkContactServiceImplTest,SfWitnessNoticeInternalPlanStateTest,SfRcaDraftRequiredFieldsTest,SfInternalWitnessAgreementPointOptionsTest,SfNuclearQualityPlanDraftVisibilityServiceTest' '-Dsurefire.failIfNoSpecifiedTests=false' '-DargLine=-javaagent:C:/Users/ikunm/.m2/repository/net/bytebuddy/byte-buddy-agent/1.17.8/byte-buddy-agent-1.17.8.jar' test -q
```

前端测试命令（在同级 `sfjzcms_ui`）：

```powershell
.\node_modules\.bin\jest.cmd src/hooks/useFreshWorkflowOptions.test.tsx src/pages/WorkContact/index.test.ts src/pages/PlanManagement/CnncQualityPlanChange/rowActions.test.tsx scripts/frontend-policy-audit.test.ts --runInBand
npm.cmd run tsc
```

## 验证边界

- SQL 用实际 MyBatis XML 在 H2 PostgreSQL 模式验证，未连接目标 PostgreSQL 做执行计划或数据量性能验证。
- 未启动浏览器、未做真实登录后的接口联调、未部署，未实测首次及连续 30 次接口耗时。
- 两仓库保留其他任务的并行改动；本任务未提交或推送 Git，未操作业务数据库。

## 最终复核

独立只读复核未发现本次授权修改的 BLOCKER/WARN/NIT：首节点实际提交、列表预创建实例、他人待办、退回轮次、历史办理人恢复、发布时空候选、业务 Controller 和 Service 接缝均已静态核对。上述全量检查的存量失败与真实环境未验收项仍保留，不表述为全量验证通过。

建议分别提交：后端 `fix: 统一所有人首节点按菜单新增权限发起`；前端 `fix: 刷新流程发起权限并统一首节点入口`。本次未执行提交。
