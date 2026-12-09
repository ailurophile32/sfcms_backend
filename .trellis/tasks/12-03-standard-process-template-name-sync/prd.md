# 标准工序与见证点模板名称同步

最新独立名称维护需求、设计与交付记录维护于前端：../../../../sfjzcms_ui/.scratch/standard-process-template-name-simple/PRD.md。历史整组同步实现见../../../../sfjzcms_ui/.scratch/standard-process-template-name-sync/PRD.md，不再作为当前交互约束。

用户明确改为四字段分别去重、分别统计，无级联、无分页；只选择一个名称即可确认。复用模板/字典表和既有同步权限，不新增数据库结构。接口改为fields预览及mappings部分提交，保留统一版本快照、实际数据约束及事务；未选字段与快照不改，字典value不变。临时录入网格不接台账列偏好。遵守当前分支、不提交及按需进程清理要求。
