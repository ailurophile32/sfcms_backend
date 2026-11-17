# 见证现场资料拍照及UUID命名

主任务及验收证据唯一来源：[前端任务](../../../../sfjzcms_ui/.scratch/witness-site-camera/PRD.md)。

后端交付：仅 `exec_site` 调用 UUID 命名并保留 PDF 预览的附件保存入口；原始显示名、回执归属、当前执行节点和办理权限保持原契约。复用 `sf_witness_notice.attachment_json`，不改表、不迁移历史文件。补充附件和量具报告继续保留原命名方式。

验证：`FileUploadAtomicSecurityTest`、`SfWitnessMaterialUploadTest`、`SfWitnessNoticeSupplementTest`。测试仅使用临时目录与内存 H2，不连接业务数据库；未启动应用服务。
