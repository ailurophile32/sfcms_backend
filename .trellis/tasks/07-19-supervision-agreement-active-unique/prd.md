# 监造协议软删除唯一校验

## Goal

修复监造协议台账新增和 Excel 导入时的唯一性判断，使软删除记录保留历史但不再阻止同业务键的新记录写入。

## Confirmed Facts

- 有效记录以“厂内工号及容量 + 项目名称”作为联合业务键。
- `del_flag = '0'` 表示有效，`del_flag = '2'` 表示软删除。
- 软删除记录不参与唯一性判断；同业务键重新录入时创建新 ID，不恢复旧记录。
- 开发库为 MySQL 8.0.45，已存在生成列 `active_unique_flag` 和唯一索引 `uk_sf_sa_active_job_project`。
- 当前后端仍会查询并恢复软删除记录，仓库建表及迁移 SQL 也尚未与实际数据库结构一致。

## Requirements

- 新增、编辑、Excel 导入及唯一性检查只查询有效记录。
- 已软删除的同业务键记录必须保留，不得被恢复、覆盖或物理删除。
- 导入遇到有效的同业务键时，继续沿用现有“覆盖已有数据”规则。
- 数据库只对有效记录执行联合唯一约束，并允许保留多条同业务键的软删除历史。
- 建表 SQL、升级 SQL 和回滚 SQL必须与运行时规则一致。
- 不改变前端接口、导入返回体、权限或相邻业务模块。

## Acceptance Criteria

- [x] 同业务键仅有软删除记录时，手工新增会插入新记录而不是恢复旧记录。
- [x] 同业务键仅有软删除记录时，Excel 导入统计为新增，不统计为更新。
- [x] 同业务键已有有效记录时，未勾选覆盖会返回现有业务错误且不写库。
- [x] 同业务键已有有效记录时，勾选覆盖仍更新现有有效记录。
- [x] 数据库允许多条软删除历史，但最多允许一条有效的同业务键记录。
- [x] 聚焦单元测试通过，相关 Maven 模块构建通过。
- [x] 提供升级 SQL、回滚 SQL及执行前检查语句。

## Out of Scope

- 前端页面和接口契约调整。
- 物理删除历史记录。
- 监造协议台账以外模块的唯一性规则。
- 自动执行生产环境数据库变更或提交 Git。

## Notes

- Keep `prd.md` focused on requirements, constraints, and acceptance criteria.
- Lightweight tasks can remain PRD-only.
- For complex tasks, add `design.md` for technical design and `implement.md` for execution planning before `task.py start`.
