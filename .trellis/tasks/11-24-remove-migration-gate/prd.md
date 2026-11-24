# 移除迁移状态依赖和数据库启动门禁

## 目标

按用户已确认方案删除整个数据库启动检查类，清除 Java、Python、可执行 SQL 对迁移状态 schema 的依赖。迁移/恢复工具保留显式快照核验和本地报告，独立权限保护不随标记逻辑删除。

## Requirements

- 本次只清理代码、脚本和文档，不连接或修改数据库，不继续此前未完成的同步。
- 两仓库在当前分支工作，不提交、不推送、不创建 PR。

## Acceptance Criteria

- [x] 应用不再注册数据库启动检查类，旧编译产物经 clean 构建清除。
- [x] 受版本管理的 Java/Python/SQL 中没有迁移状态 schema 的可执行引用。
- [x] Python 核验、恢复工具无需数据库迁移标记，损坏快照与表列不符仍被拒绝。
- [x] 历史记录已标明机制退役，删除脚本无文档悬空链接。
- [x] 后端编译打包、聚焦回归、SQL 静态核验完成。

## Notes

- Keep `prd.md` focused on requirements, constraints, and acceptance criteria.
- Lightweight tasks can remain PRD-only.
- For complex tasks, add `design.md` for technical design and `implement.md` for execution planning before `task.py start`.
