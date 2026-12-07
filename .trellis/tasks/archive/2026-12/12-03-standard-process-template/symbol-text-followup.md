# 标准工序原符号保留修复关联

2026-12-07 用户批准保留标准工序五个业务字段原符号，并要求在开发库备份、清空及重新导入原文件验收。

本轮主任务继续维护在前端本地 Issue 11，业务结论与证据只维护一份：

- [主任务与处理结果](../../../../../../sfjzcms_ui/.scratch/standard-process-template/issues/11-symbol-normalization-reimport.md)
- [实现、测试、开发库执行及回滚记录](../../../../../../sfjzcms_ui/.scratch/standard-process-template/symbol-fix-20261207/verification.md)

本仓库交付：`SfStandardProcessTemplate` 五字段复用 RAW 注解，以及切面、解析器和 PostgreSQL 的正式回归测试。API、Mapper、表结构未修改；未创建分支、提交或推送。
