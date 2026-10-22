# 实施计划

## 实施清单

- [x] 扩展后端通知规则枚举、默认配置和保存校验。
- [x] 为 RCA 协填邀请增加动作级截止时间解析，覆盖首次邀请和重邀。
- [x] 扩展逾期阶段扫描，只纳入两类 RCA 协填任务且不回算历史截止时间。
- [x] 扩展通知设置前端模型、校验、配置区和空响应保护。
- [x] 增加通知规则正向 SQL 与回滚 SQL。
- [x] 使用临时聚焦测试验证，测试通过后已删除临时测试文件。
- [x] 运行后端聚焦测试及 JDK 21 Maven 编译。
- [x] 运行前端聚焦 Jest、Biome 和 TypeScript 检查；全量 TypeScript 被仓库既有错误阻断，本轮触达文件未新增报错。
- [x] 执行代码注释门禁、项目 review checklist 和双仓库 diff 检查。

## 验证结果

- 后端临时聚焦测试：1/1 通过；JDK 21 Maven compile 通过。
- 前端临时 Jest：2/2 通过；Biome 通过；`npm run build` 通过。
- 全量 `tsc`：失败，错误位于既有 `component-tests`、`e2e`、公共组件和其他业务页面，未命中本次三个触达文件。
- `npm run test:policy`：55/57 通过，2 项失败来自既有 `config/routes.ts` 和 TableColumn 页面债务基线，与本次改动无关。
- 视觉边界：源码与构建样式检查通过；localhost 新浏览器会话无登录态，未完成登录后页面截图及交互验证，也未保存配置。
- 工作区边界：`sfjzcms_ui/src/pages/PlanManagement/Rca/index.tsx` 在本任务后段出现外部并发改动（2 增 1 删），本任务未读取、修改或纳入交付范围。

## 重点验证

- 规则默认值、启停和正整数校验。
- 分析邀请 7 天、措施邀请 14 天、停用无截止时间。
- 重邀按最新规则重算，不修改其他已发任务。
- 到期扫描只更新 pending RCA 协填任务；正常 workflow task 回归不变。
- 页面接口异常不再出现 `undefined.version`。

## 建议命令

```powershell
# 后端
$env:JAVA_HOME='D:\JDK\jdk21'
$env:Path="$env:JAVA_HOME\bin;$env:Path"
mvn -pl liangyu-system -am -DskipTests compile
mvn -pl liangyu-system -am -Dtest=<聚焦测试> test

# 前端
.\node_modules\.bin\jest.cmd <聚焦测试> --runInBand
.\node_modules\.bin\biome.cmd lint <触达文件>
.\node_modules\.bin\tsc.cmd --noEmit --pretty false
```

## 回滚点

- 后端/前端代码按各自仓库文件回退。
- 数据库使用配套 rollback SQL；若规则已有运行数据，先停止回滚并人工确认。
- 不运行 `sfjz_workflow_config.sql` 等综合初始化脚本。
