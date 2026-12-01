# 中核当前版人员导入及电子签名导出

## Goal

实现已确认的中核当前版人员导入、ID匹配及电子签名/姓名降级导出。主任务及完整验收见 [前端PRD](../../../../sfjzcms_ui/.scratch/cnnc-import-signatures/PRD.md)。

## Requirements

- 仅文字姓名，图片留空；多人质控，非唯一姓名保留原因；日期可选，部门不导入。
- 仅当前厂内中核；保护实际流程签字，广核/供方/历史逻辑不扩展。

## Acceptance Criteria

- [x] 聚焦后端、Mapper、前端回归及实际文件生成通过，证据已追加主PRD。补充人员入参格式门禁8项通过；完整接口耗时及浏览器验收未执行。

## Notes

- Keep `prd.md` focused on requirements, constraints, and acceptance criteria.
- Lightweight tasks can remain PRD-only.
- For complex tasks, add `design.md` for technical design and `implement.md` for execution planning before `task.py start`.
