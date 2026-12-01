# 实施设计

主需求及验收唯一来源：[前端 PRD](../../../../sfjzcms_ui/.scratch/cnnc-import-signatures/PRD.md)。

中核导入解析器只读当前版姓名/日期，批量精确匹配未删除用户。通过可选且仅写入的signatureImport补丁进入草稿、暂存、提交、升版和手动办结；服务端重匹配并保护实际流程签字。JSON节点人员标记IMPORT及未匹配原因；普通流程推进保留未覆盖导入事实，反向动作清理失效节点。导出仅当前厂内中核允许姓名/留空并返回notices，其他warnings仍阻断。无需数据库迁移。
