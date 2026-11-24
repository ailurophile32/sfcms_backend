# 供方核电入库编辑及引用保护

主任务与唯一业务结论：[前端 PRD](../../../../sfjzcms_ui/.scratch/supplier-nuclear-direct-edit/PRD.md)。

后端放行最新版已入库供方记录的普通编辑；按未删除供方见证引用保护来源定义，保留厂内流程及历史只读规则。详情提供业务编辑资格和引用原因，保存在来源行锁内重新查询校验；无数据库迁移或部署。

验证记录随前端主任务统一交付，相关测试为 SupplierNuclearQualityPlanServiceTest、SfNuclearWitnessSourceProtectionTest、SupplierNuclearPlanSelectionServiceTest 及来源保护工具/Mapper 回归。
