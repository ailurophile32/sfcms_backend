# 质量计划图片流程图

主需求与验收记录见 [前端主任务](../../../../sfjzcms_ui/.scratch/quality-plan-flow-image/PRD.md)。

本任务复用 sf_nuclear_quality_plan.form_json，增加可空 ddpProcessFlowImage；不改数据库结构，不执行SQL。前后端同批交付，后端负责字段授权/保留、真实图片校验、版本与修改快照、完整Word/PDF末尾嵌图。已有改动保留。
