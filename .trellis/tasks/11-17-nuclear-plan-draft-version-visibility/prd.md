# 修复厂内核电升版草稿遮蔽旧版台账

## Goal

修复厂内核电质量计划升版暂存后，其他账号因“旧版不是链尾、新版是他人草稿”而从台账看不到整个计划的问题。

## Requirements

- 主需求与已确认边界维护于[前端主任务](../../../../sfjzcms_ui/.scratch/nuclear-plan-draft-version-visibility/PRD.md)。
- 仅调整厂内共享列表查询：按可信登录身份排除他人草稿，再按版本系列选择最新可见版本。系列使用 `coalesce(version_root_id, plan_id)`，新旧沿用历史查询的 `plan_id` 顺序。
- 选出版本后才应用用户筛选、排序、分页与导出；列表和原生 COUNT 必须共用相同查询主体。
- 复用 `sf_nuclear_quality_plan` 的 `plan_id/version_root_id/previous_plan_id/next_plan_id/status/create_user_id/create_by/plan_scope/del_flag`；不改表、不迁移数据、不新增 API/字段。
- 真实版本身份、详情草稿归属、旧版只读与升版资格、供方链尾规则及下游来源校验保持不变。

## Acceptance Criteria

- [x] 广核、中核：创建人看 B 草稿，其他人（含管理员）看 A；独立新草稿仍不外露。
- [x] B 编制/审批后所有人看 B，退回首节点后其他人恢复看 A；换人连续升版按新草稿归属选择。
- [x] 列表、COUNT、分页、搜索、筛选和当前视图导出一致，所选失效或含他人草稿时整体拒绝。
- [x] 旧版保持真实 ID、历史标记与升版限制；历史入口可查，他人草稿直接读取与子资源读取仍拒绝。
- [x] 供方列表及下游来源回归通过；无前端业务改动。

## Notes

- 用户已于本次对话确认方案并明确要求实施。当前分支工作，不建分支/worktree，不提交或推送。
- 仅启动聚焦 Maven 测试所需进程，完成后确认退出；不启动应用、连接业务库或运行浏览器。
- 实现和验证已完成，详见 [validation.md](validation.md)。未提交、未推送、未部署。
