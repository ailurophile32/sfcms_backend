# 关闭确认清单结果选项调整

主任务及已确认方案：[前端 PRD](../../../../sfjzcms_ui/.scratch/rca-close-result/PRD.md)。

后端修改枚举选项标签及候选集合，新增历史禁用选项元数据，关闭时仅接受通过结果。
继续复用 `sf_rca_report.form_json.closeVerify.items[].result`，不改表、不迁移数据；保留历史编码解析、暂存和审计回显。
当前分支实施，保留既有修改，不提交或推送。定向 JUnit 及双仓验证结果记录在主任务 Issue。
