# 五个菜单硬编码治理实施清单

## 第一批：监造协议

- [x] 追踪前端页面、API、Controller、Service、Mapper、SQL 和上传组件。
- [x] 按 `dictType` 获取协议状态、监理方、分解状态和 AB 状态，删除静态回退及菜单 ID。
- [x] 新建默认值读取字典默认项，签订情况固定为空，后端校验非法值。
- [x] 新增 `/meta` 和专用附件上传/保存校验。
- [x] 联合唯一覆盖 CRUD、复制、导入、恢复、校验和风险查询。
- [x] 增加导入 `overwriteExisting`，默认不覆盖。
- [x] 更新初始化 SQL，并提供独立正向/回滚迁移 SQL。

## 第二批：高风险状态和 Excel

- [x] 见证点模板集中 Excel schema、别名、唯一字段和修正天数规则，新增 `/meta`。
- [x] 生产调度集中五表 schema、状态语义和导入结果字段，新增 `/meta`。
- [x] 前端移除裸状态码判断并消费模块元数据。

## 第三批：中低风险统一

- [x] 工区状态读取 `sys_normal_disable` 并使用语义常量。
- [x] 见证点模板移除静态字典回退和重复唯一/范围定义。
- [x] 部套件计划集中年月格式和 Excel schema，新增 `/meta`。

## 验证

- [x] JDK 21 运行 5 个相关 Service 测试类，共 28 条用例通过。
- [x] JDK 21 执行 `mvn -pl liangyu-admin -am -DskipTests compile`，五模块编译成功。
- [x] 前端 Biome 检查通过；聚焦 Jest 已有 3/3 通过记录，最终复跑停在 Umi `Preparing` 后终止。
- [x] 前端 TypeScript 全量检查被既有 `ComponentPlanListSummary.spec.tsx:14` 的 TS1209 阻断。
- [x] 前端生产构建成功，Webpack 用时 8.90 分钟。
- [x] 全局搜索遗留菜单 ID、静态回退、裸状态判断和重复唯一口径。
- [x] 检查两个仓库 diff、状态、SQL、测试文件和临时文件。
- [x] 输出正向/回滚 SQL、diff 范围、测试结果及中文 commit message 建议。
