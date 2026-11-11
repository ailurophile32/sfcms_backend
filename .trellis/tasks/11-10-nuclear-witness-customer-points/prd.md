# 核电来源厂内见证取点规则

用户于2026-11-10明确要求实施已确认方案。仅从B、II提取W/H；A、I、C不生成候选。同一行C含W/H时，B候选保留原备注并追加“；业主见证点”（原备注为空时省略分号，已有标记不重复追加）。C为R、空白或占位符时不标记，II不增加标记。

候选生成、下拉“无见证点”判断和创建前重查统一规则；模板匹配及未匹配分支一致。复用现有`sf_internal_witness_plan.remark`，不改表和接口，合并备注超过500字时创建前拒绝，不截断。既有计划与原质量计划内容不迁移、不删除；B、II来源键保持稳定，旧A/I/C键拒绝创建。

前端只调整候选说明及空结果提示，保留表格布局、样式、现有备注列与列偏好。前端记录：[PRD](../../../../sfjzcms_ui/.scratch/nuclear-witness-customer-points/PRD.md)。

验证：聚焦Service测试覆盖筛选、模板展开、行内备注、去重、长度、创建重查和实际Mapper入参；前端规范静态门禁。无浏览器验收、部署、数据库操作，不启动开发服务。使用JDK21、Maven3.9.9与项目既有JUnit/Mockito；测试进程用毕退出。

## 实施与验证记录

2026-11-10 已完成。后端仅修改`SfInternalWitnessPlanServiceImpl`并新增`SfInternalWitnessNuclearPointOptionsTest`；前端仅修改`NuclearPlanPicker.tsx`两处提示。不变更Controller、Mapper、实体、API、表结构或历史数据。模板匹配、去重和工号规则沿用现有路径。

- 新增回归：`mvn.cmd -B -pl liangyu-system -am "-Dtest=SfInternalWitnessNuclearPointOptionsTest" "-Dsurefire.failIfNoSpecifiedTests=false" test`，21项通过，主代码及测试编译通过。覆盖B/II的W/H拆分及稳定来源键、排除A/I/C/R、同一行C与备注、原备注和重复标记、多模板及未匹配、旧候选拒绝、创建时重新读取来源并传递给真实Mapper写入边界、合并备注500/501字。使用Mapper替身，无数据库连接。
- 相关原有回归：`mvn.cmd -B -pl liangyu-system -am "-Dtest=SfInternalWitnessAgreementPointOptionsTest#nuclearSourceRequiresCompletedLatestPlanInBothReadAndLockedPaths+nuclearAndJobNumberSourcesUseTheCurrentFirstAgreementOwner" "-Dsurefire.failIfNoSpecifiedTests=false" test`，2项通过。
- 首次扩展运行两个完整测试类：53项中52项通过，`mapsCurrentAndLegacyWorkflowNodesToPublicPlanStatuses`失败：旧断言期望状态`[0,2,3,4,5,7]`，现有枚举含状态8“见证不合格请重发通知单”。已核对HEAD即含状态8；本次未修改该枚举或旧测试，不扩大范围修正。
- 前端全仓门禁：`.\node_modules\.bin\jest.cmd scripts/frontend-policy-audit.test.ts --runInBand`，57项中53项通过、4项失败；失败由既有固定业务路由4处、公共组件内部路径导入12处、`RelatedKnowledgeBadge.tsx`的AntD直引1处引起，均未命中本次修改文件。未更新或放宽基线。
- 使用现有`auditFrontendPolicy`对`NuclearPlanPicker.tsx`定向过滤，结果0项；TypeScript `transpileModule`执行TSX语法检查，0错误，不输出文件。临时命令环境设置`TS_NODE_COMPILER_OPTIONS={"module":"Node16","moduleResolution":"Node16"}`，不修改项目配置。该检查不等于全项目类型检查。
- 两仓库`git diff --check`通过。前端只改说明文字，未增加组件、样式、列定义或权限规则；无浏览器验收，未运行前端构建或全项目类型检查。
- 主任务开始时后端已有`QualityReleasePackingList.java`及其测试改动，前端已有`QualityMonitorRelease/index.tsx`及`.scratch/packing-list-job-prefix/`，均保留。
- 本轮仅启动同步Maven/JUnit及Jest/静态检查进程，未监听业务端口；初次Maven JVM PID为12648，全部命令均已返回并退出。原有JVM PID35464、40788未操作；没有启动开发服务器或数据库实例，没有生产部署及数据库操作。

建议提交信息：后端`调整核电来源见证点范围并保存业主备注`；前端`同步核电见证点候选范围与业主备注说明`。
