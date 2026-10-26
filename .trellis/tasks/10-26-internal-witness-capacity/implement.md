# 实施计划

## 1. 编码前复核

- [x] 确认 JDK、Maven、Spring Boot 和模块结构。
- [x] 完整阅读即将修改的实体、Service、导出注册、前端共享列定义及相关测试。
- [x] 记录两个仓库修改前 dirty baseline，避开用户已有改动。

## 2. 后端实现

- [x] 新增 `JobNoCapacityParser` 及解析单元测试。
- [x] 为 `SfInternalWitnessPlan` 增加非持久化 `capacityMw` 字段。
- [x] 在列表、详情和当前视图导出数据路径统一补充容量值。
- [x] 当前视图导出注册 `capacityMw`，固定完整导出保持不变。
- [x] 更新 `TableConfigurationRegistry` 和精确集合回归测试。

## 3. 前端实现

- [x] 类型增加 `capacityMw?: number | null`。
- [x] 共享业务列定义在工号后增加“容量值”，空值显示“未分类”。
- [x] 更新列偏好注册回归测试，保持页面和注册表复用同一来源。

## 4. 验证

- [x] 后端解析器、列注册、当前视图导出和固定完整导出聚焦测试通过。
- [x] 后端相关模块编译通过。
- [x] 前端 Biome lint、Jest 和生产构建通过。
- [x] 按项目 review checklist 检查范围、列偏好、导出、注释和兼容性。
- [x] 检查两个仓库最终 diff，没有包含用户已有改动或临时文件。

## 5. 收尾

- [x] 记录双仓 diff 范围和验证结果。
- [x] 更新 `D:\量誉工作日志\work-log` 中项目日志与当日汇总。
- [ ] 给出前后端中文建议 commit message，等待用户批准后再提交。

## 验证结果

- 后端 JDK 21 reactor 编译：`mvn -pl liangyu-admin -am -DskipTests compile` 通过。
- 后端容量解析、列注册、当前视图导出：32 项测试通过。
- 后端控制器与固定完整导出契约：5 项测试通过，固定 28 列未增加容量列。
- 前端相关 Jest：4 个套件、59 项测试通过；生产构建通过。
- 前端 Biome lint：通过，保留页面既有 `selectedComponentName` 未使用警告。
- 全量 `tsc --noEmit`：未通过；错误覆盖既有组件、E2E、共享列定义等多个区域，本次新增容量字段未形成独立新增错误，生产构建与相关测试均通过。

## 参考验证命令

```powershell
# 后端
$env:JAVA_HOME='D:\JDK\jdk21'
$env:Path="$env:JAVA_HOME\bin;$env:Path"
mvn -pl liangyu-system -Dtest=JobNoCapacityParserTest,TableConfigurationRegistryTest test
mvn -pl liangyu-admin -am '-Dtest=SfInternalWitnessPlanControllerCurrentViewExportTest,SfInternalWitnessPlanCompleteExportContractTest' '-Dsurefire.failIfNoSpecifiedTests=false' test
mvn -pl liangyu-admin -am -DskipTests compile

# 前端
.\node_modules\.bin\biome.cmd lint src/component/tableColumnPreference/definitions/planManagement.ts src/types/planManagement/internal-witness-plan.d.ts
.\node_modules\.bin\jest.cmd src/component/tableColumnPreference/planManagement.test.ts src/component/tableColumnPreference/registry.test.ts src/pages/PlanManagement/InternalWitnessPlan/exportAdapter.test.ts --runInBand
npm run build
```
