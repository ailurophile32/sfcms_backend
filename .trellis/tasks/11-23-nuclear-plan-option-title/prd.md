# 核电质量计划候选补充名称

## 目标

前端主任务：../sfjzcms_ui/.scratch/nuclear-plan-option-title/PRD.md。仅厂内候选补充 planTitle，复用已有 plan_title，不改表、不迁移；两边现有名称搜索保留。

## 需求与边界

- 业务结论及验收记录以 [前端主任务](../../../../sfjzcms_ui/.scratch/nuclear-plan-option-title/PRD.md) 为准。
- 厂内核电候选查询补选已有 `sf_nuclear_quality_plan.plan_title`，在专用结果映射及候选实体补充可空 String `planTitle`。
- 不改表、不迁移、不持久化到见证计划；现有名称搜索 SQL、项目和来源过滤保持原样。
- 供方接口已返回 `planTitle` 且支持名称搜索，后端不改动。

## 验收标准

- [x] 真实 MyBatis 映射返回名称及空名称。
- [x] 名称搜索继续满足项目、来源、状态、最新版本及删除过滤。
- [x] 聚焦后端测试通过；本轮不启动开发服务。

## 验证记录

37 个后端测试全部通过。完整命令、日志、前端回归和未验证项见 [主任务验证记录](../../../../sfjzcms_ui/.scratch/nuclear-plan-option-title/issues/01-option-title.md)。本轮不改库、不迁移、不部署、不重启服务。
