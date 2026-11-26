package com.liangyu.system.utils;

import com.liangyu.system.domain.vo.MailSourceCandidate;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.enums.MailType;
import com.liangyu.system.enums.WorkflowTaskRecordType;
import java.util.List;
import java.util.Map;

/**
 * 把站内流程任务归到邮件类型。判定口径与铃铛文案（SysWorkflowTaskMapper.taskNoticeContent）一致，
 * 只读取任务上已有的记录类型、动作和备注，不新增任何业务标记。
 */
public final class MailSourceClassifier
{
    /** RCA 旧数据用办理任务承载协填，与 SysWorkflowInstanceServiceImpl 写入的备注一致。 */
    private static final String RCA_ADDED_ASSIGNEE_REMARK = "当前节点追加办理人";

    /** 流程办结时的抄送备注，与 SysWorkflowInstanceServiceImpl 写入的抄送时机一致。 */
    private static final String CC_FLOW_FINISHED_REMARK = "cc:flow_finished";

    /** 业务提醒没有流程表单，按 sys_business_notification.business_type 给出展示名称。 */
    private static final Map<String, String> REMINDER_BUSINESS_NAMES = Map.of(
            "INTERNAL_WITNESS_PLAN", BusinessFormKey.INTERNAL_WITNESS_PLAN.formName(),
            "SUPERVISION_AGREEMENT", "监造协议台账",
            "DQT_UPLOAD", "电气通上传",
            "WITNESS_NOTICE_AREA_OVERDUE", BusinessFormKey.WITNESS_NOTICE.formName(),
            "RCA_ANALYSIS_FILL_COMPLETED", BusinessFormKey.RCA.formName(),
            "RCA_MEASURE_FILL_COMPLETED", BusinessFormKey.RCA.formName());

    private MailSourceClassifier()
    {
    }

    /** 流程任务扫描的邮件类型；记录类型不在待办、通知范围内时返回 null。 */
    public static MailType classifyWorkflowTask(MailSourceCandidate candidate)
    {
        Integer recordType = candidate.getRecordType();
        if (recordType == null)
        {
            return null;
        }
        if (recordType == WorkflowTaskRecordType.TASK.getCode())
        {
            if (Integer.valueOf(BusinessFormKey.RCA.code()).equals(candidate.getFormKey())
                    && RCA_ADDED_ASSIGNEE_REMARK.equals(candidate.getRemark()))
            {
                return MailType.RCA_ASSIST;
            }
            return Boolean.TRUE.equals(candidate.getTransferred()) ? MailType.WORKFLOW_TRANSFER : MailType.WORKFLOW_TODO;
        }
        if (recordType != WorkflowTaskRecordType.CC_NOTICE.getCode())
        {
            return null;
        }
        String action = candidate.getActionCode() == null ? "" : candidate.getActionCode();
        return switch (action)
        {
            case "analysisFill", "measureFill" -> MailType.RCA_ASSIST;
            case "attachmentUpload" -> MailType.ATTACHMENT_COOPERATION;
            case "issueNotice" -> MailType.ISSUE_NOTICE;
            case "deptHeadNotice" -> MailType.WORK_CONTACT_DEPT_HEAD_NOTICE;
            // 铃铛把其他通知型记录都按抄送展示，邮件保持一致。
            default -> CC_FLOW_FINISHED_REMARK.equals(candidate.getRemark()) ? MailType.WORKFLOW_FINISHED
                    : MailType.WORKFLOW_CC;
        };
    }

    /** 业务提醒可能出现的业务类型名称，投递记录的“业务类型”筛选项使用。 */
    public static List<String> reminderBusinessNames()
    {
        return REMINDER_BUSINESS_NAMES.values().stream().distinct().sorted().toList();
    }

    public static String reminderBusinessName(String businessType)
    {
        return businessType == null ? "" : REMINDER_BUSINESS_NAMES.getOrDefault(businessType, "");
    }
}
