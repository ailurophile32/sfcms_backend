# 见证通知工区逾期通知负责人A

## Goal

见证通知的“见证通知信息录入（工区填写）”节点进入逾期后，除保留原工区办理人的逾期待办外，向对应监造协议台账负责人 A 发送逾期升级通知。

## Requirements

- 仅识别见证通知流程中 `sectionKeys` 含 `notice_entry` 的当前办理节点。
- 逾期口径沿用当前流程任务 `due_time`，不修改节点办理时限配置。
- 负责人 A 取监造协议台账 `owner_names` 第一位；优先使用流程启动时冻结的负责人 A，旧实例缺少冻结值时按通知工号查询最新有效协议台账。
- 负责人 A 只接收站内通知和邮件，不新增办理任务，不获得提交、转办等流程权限。
- 同一流程实例、节点轮次和负责人 A 只生成一条开放通知；重复扫描必须幂等。
- 原工区任务完成、取消、流程离开该节点、规则停用或负责人失效后，关闭开放的站内升级通知。
- 若负责人 A 已是当前节点有效通知办理人，不重复生成升级通知。
- 不修改前端页面和公开接口。
- 新增通知规则和邮件模板数据必须提供 PostgreSQL 正向与回滚 SQL，不执行目标数据库。

## Acceptance Criteria

- [x] 工区填写节点逾期时，负责人 A 获得优先级为逾期的站内通知。
- [x] 对应邮件使用专用“工区填写逾期”模板发送给负责人 A。
- [x] A 角没有新增 `sys_workflow_task` 办理任务，流程权限与办理人集合保持不变。
- [x] 多个工区办理人或重复分钟扫描不会给同一 A 重复生成开放通知。
- [x] 负责人为空、无效或停用时不生成通知，原流程不受阻断。
- [x] 源任务失效后开放通知被解决/取消。
- [x] 新实例使用冻结 A；旧实例可按工号回退查询最新有效协议 A。
- [x] 前端仓库无功能代码改动，现有未跟踪文件不触碰。
- [x] 聚焦 Mapper、邮件分类、通知派发测试及 Maven 编译通过。

## Notes

- Keep `prd.md` focused on requirements, constraints, and acceptance criteria.
- Lightweight tasks can remain PRD-only.
- For complex tasks, add `design.md` for technical design and `implement.md` for execution planning before `task.py start`.
