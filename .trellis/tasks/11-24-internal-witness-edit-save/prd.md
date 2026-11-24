# 厂内见证计划编辑保存

主任务、业务结论及验证证据统一维护在[前端任务](../../../../sfjzcms_ui/.scratch/internal-witness-edit-save/PRD.md)。

本仓库仅修改 `SfInternalWitnessPlanServiceImpl.updateInternalWitnessPlan`：判重键未变时保留原唯一键；改键时继续校验重复。正式回归测试为 `SfInternalWitnessPlanEditDuplicateTest`，并联跑原附件联动入口测试。未改表、未操作业务数据、未部署。
