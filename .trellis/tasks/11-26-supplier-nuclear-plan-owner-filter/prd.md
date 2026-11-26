# 供方核电质量计划全部与仅自己筛选

前端为主任务，业务口径和验证结论统一维护于[需求记录](../../../../sfjzcms_ui/.scratch/supplier-nuclear-plan-owner-filter/PRD.md)。

## 后端实施范围

- 供方列表增加可选 onlyMine（缺省 false），会话用户覆盖内部 ledgerCreatorUserId。
- 厂内列表忽略筛选，Mapper 仅对供方 scope 添加 create_user_id 过滤，列表与 COUNT 同源。
- 复用现有表和字段，不改库；当前版本创建人为空时不匹配仅自己。
- 补充 Controller 防伪/兼容及 Mapper 筛选、分页、总数和升版归属回归。
