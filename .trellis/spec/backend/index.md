# Backend Development Guidelines

> Best practices for backend development in this project.

---

## Overview

按任务读取下列已维护规范；标记 To fill 的模板仅供后续完善，不是必读门禁。跨仓协作、测试留存与执行授权见[项目协作规则](../../../docs/engineering/project-rules.md)。

---

## Guidelines Index

| Guide | Description | Status |
|-------|-------------|--------|
| [Directory Structure](./directory-structure.md) | Module organization and file layout | To fill |
| [接口与流程契约](./api-workflow-contracts.md) | 接口、权限、流程与后端字段契约 | In use |
| [RCA 合并表与协填](./rca-collaboration-contract.md) | 单表、邀请、执行字段与协填归档 | In use |
| [Database Guidelines](./database-guidelines.md) | ORM patterns, queries, migrations | In progress |
| [Knowledge Hot Search](./knowledge-hot-search.md) | Search counting, rolling popularity, auxiliary failure isolation and safe migration | In use |
| [Module Metadata Contracts](./module-metadata-contracts.md) | Five-menu metadata, Excel, composite-key, and attachment contracts | In use |
| [Internal Witness Plan Capacity Contract](./internal-witness-capacity-contract.md) | Derived job-number capacity, API field, display, and export contract | In use |
| [RCA Assist Fill Timeout](./rca-assist-fill-timeout.md) | Frozen invitation deadlines and notification-setting contract | In use |
| [Error Handling](./error-handling.md) | Error types, handling strategies | To fill |
| [Quality Guidelines](./quality-guidelines.md) | Code standards, forbidden patterns | To fill |
| [Logging Guidelines](./logging-guidelines.md) | Structured logging, log levels | To fill |

---

## How to Fill These Guidelines

For each guideline file:

1. Document your project's **actual conventions** (not ideals)
2. Include **code examples** from your codebase
3. List **forbidden patterns** and why
4. Add **common mistakes** your team has made

The goal is to help AI assistants and new team members understand how YOUR project works.

---

语言与文档维护边界遵循[项目协作规则](../../../docs/engineering/project-rules.md#规则归属)，既有英文历史材料按实际触达范围更新。
