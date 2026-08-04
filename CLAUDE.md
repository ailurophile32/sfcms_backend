# sfjzcms 后端（Claude Code 索引）

Spring Boot 4.0.6 + JDK 21 + MyBatis + Druid + PageHelper，包名 `com.liangyu`，artifactId `liangyu`，版本 3.9.2。本文件是 Claude Code 快速入口，**不重复** Trellis 已有内容。

## 模块布局

| 模块 | 职责 |
| --- | --- |
| `liangyu-admin` | 启动入口、控制器、前端接口层 |
| `liangyu-framework` | 通用框架：安全、缓存、拦截、AOP、过滤器 |
| `liangyu-system` | 系统模块：用户/角色/菜单/字典/配置/通知 |
| `liangyu-common` | 通用工具、注解、常量、异常、POJO |
| `liangyu-generator` | 代码生成器 |
| `liangyu-quartz` | 定时任务调度 |

## 启动 / 构建 / 测试

```bash
# Windows 启动
ly.bat
# 或
mvn -pl liangyu-admin -am spring-boot:run

# 打包（跳过测试）
mvn -pl liangyu-admin -am clean package -DskipTests

# 运行测试
mvn test
mvn -pl liangyu-system test
```

默认端口 8080。健康检查：

```bash
curl -sS -o /dev/null -w "%{http_code}\n" http://localhost:8080/
curl -sS -o /dev/null -w "%{http_code}\n" -X POST http://localhost:8080/login \
  -H "Content-Type: application/json" -d '{"username":"admin","password":"admin123"}'
```

## 必读文档（按场景进入）

- **协作规则**：根 `../AGENTS.md` —— 提交归属、commit 语言、SQL 回滚、删除策略。
- **Trellis 工作流**：`.trellis/workflow.md` —— 开发阶段、任务管理、spec 注入方式。
- **编码 spec**：`.trellis/spec/backend/` + `.trellis/spec/guides/` —— 包/层级的编码约定；trellis-before-dev skill 会自动注入。
- **领域知识**：`sf-supervision-management-domain-glossary` / `-coding-conventions` / `-scope-boundary` / `-review-checklist` —— 上发监造管理业务术语、规范、范围边界、DoD。

## 硬规则（详见根 AGENTS.md 与 .trellis/spec）

- 涉及 DB 变更必须给 SQL + 回滚 SQL。
- 所有删除一律逻辑删除，不执行物理 `DELETE`。
- 业务模块的 `type/status/state/stage/mode/flag` 等有限集合字段必须用数值列 + 后端枚举类，不落库中文或英文文案。
- 较长查询/统计/列表查询必须用 `EXPLAIN` 验证执行计划，不交付会慢查询的实现。
- 工作流节点会签规则：`0` 或签（一人完成即流转），`1` 会签（全部完成才流转）；退回时取消同节点其他待办，办理历史保留。
- 工作流办理人以用户 ID 为唯一标识，角色/部门只用于筛选和展示，不参与运行时匹配。
- 新增/修改类、接口、枚举、公共方法、复杂私有方法必须写意图注释（"为什么"这样写），普通 getter/setter 不堆注释。
- 默认采用最小可用改动，不新增不必要依赖、不做未要求的抽象和重构。

## 提交归属

- 本仓库改动 → `sfjzcms` 分支提交。
- 跨前后端任务：后端提交后，再到 `sfjzcms_ui` 处理前端，不混在一个 commit。
- commit message 默认中文，完成目标后先给建议消息等审批再提交。
