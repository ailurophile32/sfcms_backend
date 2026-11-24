# 见证通知单本次导出字段别名

需求与验收主记录：[前端 PRD](../../../../sfjzcms_ui/.scratch/witness-document-aliases/PRD.md)。本任务沿用当前分支，不创建分支、worktree、提交或 PR。

后端范围：专用生成请求新增 `documentAliases`；Controller 先按原始通知准备权限事实，再独立传递别名。生成服务只在文档副本和文本槽位替换输出值，不改库、实体、Mapper 或来源查询。

验证：三类真实 DOC/XLS 文件回读、同值字段隔离、空值恢复、后续下载恢复、请求反序列化及厂内/供方 Controller 委托。证据与完整命令见主记录目录。
