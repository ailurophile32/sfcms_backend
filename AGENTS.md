# sfjzcms 后端入口

先读取[项目协作规则](docs/engineering/project-rules.md)，再按任务读取：

- 数据库、Mapper、SQL：[数据库规范](.trellis/spec/backend/database-guidelines.md)。
- 接口、权限和流程：[接口与流程契约](.trellis/spec/backend/api-workflow-contracts.md)及[后端规范索引](.trellis/spec/backend/index.md)中相关模块。
- 后端实施任务：[Trellis 工作流](.trellis/workflow.md)。其任务工具负责记录，不替代项目协作规则中的实施授权和交付边界。
- 前端联动：[前端入口](../sfjzcms_ui/AGENTS.md)。

修改 Spring Boot 代码前，从 `pom.xml`、子模块 POM、构建脚本及部署配置核对 JDK、Maven、Spring Boot、模块和依赖版本；不要从旧文档推定当前环境。

涉及业务术语、范围、实现或验收时，按场景使用环境已安装的 `sf-supervision-management-domain-glossary`、`sf-supervision-management-scope-boundary`、`sf-supervision-management-coding-conventions`、`sf-supervision-management-review-checklist`。缺少可选工具时直接读取仓库规范，不依赖不存在的 Skill 自动注入。
