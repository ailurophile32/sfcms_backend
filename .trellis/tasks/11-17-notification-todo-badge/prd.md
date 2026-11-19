# 待办角标与通知一键已读边界

用户已确认并授权实施：铃铛使用 `todoTotal + unreadTotal`，待办阅读不减少角标；一键已读只处理普通通知，不处理流程待办、RCA 协填、附件协作和沟通待回复。

范围：后端批量已读 Mapper、调用参数及契约说明；前端 `../sfjzcms_ui` 的 HeaderRightContent 和接口注释；前后端聚焦回归。接口路径、返回结构、数据库结构和业务办理流程保持原状，无数据库脚本执行。

## 验收

- 待办全部已读时仍计入角标；办结后随 todoTotal 减少。
- 一键已读只更新当前用户的普通通知，保留各类待办的阅读及办理状态。
- 沟通待回复不被一键已读覆盖。
- 无未读通知时按钮禁用；操作失败保留角标。
- 聚焦 Jest、MyBatis/H2 与相关服务测试通过，检查 diff、注释及样式。

## 进度

- [x] 核对当前代码、调用方及构建环境
- [x] 完成最小修改与回归测试
- [x] 执行验证并记录结果

## 验证结果

- 后端：`mvn -pl liangyu-system -am "-Dtest=SysWorkflowTaskReadMapperTest,SysWorkflowCommunicateRuntimeActionTest" "-Dsurefire.failIfNoSpecifiedTests=false" test`，84 项通过，编译成功。
- 前端：`node_modules/.bin/jest.cmd src/components/AppLayout/HeaderRightContent.test.tsx --runInBand`，4 项通过。
- 前端：`node_modules/.bin/biome.cmd lint src/components/AppLayout/HeaderRightContent.tsx src/components/AppLayout/HeaderRightContent.test.tsx`，通过。
- 前端：`node_modules/.bin/tsc.cmd --noEmit --pretty false`，未通过；最终输出 48 条错误，均未命中本次 HeaderRightContent、其新增测试或 services/system/workflowRuntime。错误包括既有组件测试 MountResult API、e2e 参数类型、旧图表缺少 @antv/xflow 等，不扩大本次范围。
- 两仓库 `git diff --check` 通过。注释门禁已检查；铃铛、角标与一键已读的 className、布局、默认/hover/focus/disabled 样式保持原状，静态检查通过。
- BLOCKER：未发现本次改动引入的阻断问题。WARN：全量类型检查存在上述范围外错误；未做浏览器及部署数据库运行态验收。NIT：无。
- 无数据库迁移或数据修复脚本，无接口路径或响应字段变更，无提交及推送。既有 application.yml、bin/single-jar、release、dist.tar.gz 和已有 e2e 产物保留。

## 建议提交

- 后端：`fix: 限制通知一键已读范围并保留各类待办状态`
- 前端：`fix: 铃铛按待办总数与未读通知计数`
