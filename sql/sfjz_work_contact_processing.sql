-- 工作联系单示踪话题3：项目经理协调与业务部门处理。
-- 办理意见、办理人和办理时间继续使用 sys_workflow_task 历史，本表只保存业务回复附件。

ALTER TABLE `sf_work_contact`
  ADD COLUMN `business_reply_attachment_json` text
    COMMENT '业务部门回复附件元数据JSON'
    AFTER `feedback_attachment_json`;

