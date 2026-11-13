# 流程 SQL 启动参数绑定修复

## 问题与范围

Jenkins 测试后端启动时，`initializeBatchSerialization` 展开 `SysWorkflowTransitionMapper.applyChanges` 报 `list` 为空。提交 `44ac6868` 将共享片段集合固定为 `list`，但合并写入传入 `insertedTasks`；同时三组 JSON 片段固定为 `rowsJson`，与合并调用方不一致。

仅修复四份流程 Mapper 的共享参数绑定，保留预编译参数、独立写入及合并写入语义。无接口、表结构或业务数据迁移，前端不变。用户已授权修复、验证、提交并推送到 `Pgsql`。

## 验收与进度

- [x] 定位启动错误及同根因 JSON 参数问题。
- [x] 回归测试在修复前复现真实 Mapper 展开/绑定错误。
- [x] 统一命名参数，独立调用适配原始入参，移除失效 include property。
- [x] 启动预热完成全部语句准备且不执行 SQL；独立及合并写入参数正确隔离。
- [x] 聚焦测试和后端打包通过，自检无阻断项。

## 环境

POM：Java release 21、Spring Boot 4.0.6、MyBatis starter 4.0.1、Druid 1.2.28。本地 JDK 21.0.10、Maven 3.9.15；Jenkins 日志为 JDK 21.0.13。验证不连接或修改业务数据库。

## 验证记录

- 修复前新增 4 项测试：1 项通过、1 项失败、2 项错误，分别捕获启动 `list` 为空、运行时 `list` 缺失及 `rowsJson` 缺失。
- 修复后执行 `mvn -pl liangyu-system -am -Dtest=SysWorkflowStartupMapperTest,SecondScanSqlSecurityTest,SfInternalWitnessListReadContextMapperTest -Dsurefire.failIfNoSpecifiedTests=false test`：11 项全部通过。
- `mvn -pl liangyu-admin -am -DskipTests package` 成功；部署 JAR 内嵌 system JAR 中的四份 Mapper 与源码逐字节一致。打包阶段跳过测试，测试结果以此前聚焦执行为准。
- 真实 MyBatis XML 与参数处理器参与回归；仅 JDBC Connection/PreparedStatement 使用替身。启动方法完成 12 条 SQL 的准备并关闭资源，没有执行 SQL。
- 按项目审查清单自检：无 BLOCKER；不改变权限、流程节点、事务和数据库字段。WARN：未在 Jenkins 服务器实际重启，现场仍需合入 `Pgsql-test` 后重新部署确认。
- 规范复核：沿用既有 Mapper 参数绑定与共享片段约定，无新增架构或业务规则。后续共享 SQL 参数整改需同时覆盖所有 include 调用方及实际参数绑定，不能只校验展开后的 SQL 文本。
