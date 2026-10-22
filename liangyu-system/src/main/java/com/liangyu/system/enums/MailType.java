package com.liangyu.system.enums;

import java.util.Arrays;
import java.util.List;

/**
 * 邮件类型，编码与 sys_mail_task.mail_type、sys_mail_template.mail_type 一致。
 * 每类邮件只对应一种站内消息来源，邮件不新增站内没有的消息。
 */
public enum MailType
{
    /** 流程办理待办，含退回、驳回后重新到达的待办。 */
    WORKFLOW_TODO(0, "流程待办", true, null),
    /** 转办后新办理人的待办。 */
    WORKFLOW_TRANSFER(1, "转办待办", true, null),
    /** RCA 组织原因分析、纠正措施协填邀请。 */
    RCA_ASSIST(2, "RCA协填", true, null),
    /** 质量监装放行附件上传协作。 */
    ATTACHMENT_COOPERATION(3, "附件上传协作", true, null),
    /** 节点进入、节点完成等流程抄送。 */
    WORKFLOW_CC(4, "流程抄送", true, null),
    /** 厂内见证计划下达通知。 */
    ISSUE_NOTICE(5, "下达通知", true, null),
    /** 流程办结抄送。 */
    WORKFLOW_FINISHED(6, "办结通知", true, null),
    /** 流程沟通留言。 */
    WORKFLOW_MESSAGE(7, "沟通留言", true, null),
    /** 流程待办进入临期阶段。 */
    TODO_DUE_SOON(8, "待办临期", true, null),
    /** 流程待办进入逾期阶段。 */
    TODO_OVERDUE(9, "待办逾期", true, null),
    /** 厂内见证计划到达提前通知日期。 */
    WITNESS_ADVANCE_INTERNAL(10, "见证提前通知", false, SysNotificationRuleCode.WITNESS_ADVANCE_INTERNAL),
    /** 监造协议未签订预警。 */
    AGREEMENT_UNSIGNED(11, "协议未签订预警", false, SysNotificationRuleCode.AGREEMENT_UNSIGNED),
    /** 电气通资料待处理提醒。 */
    DQT_UPLOAD(12, "电气通上传提醒", false, SysNotificationRuleCode.DQT_UPLOAD),
    /** 厂内见证计划未关联通知单预警。 */
    IWP_UNLINKED_NOTICE(13, "IWP未关联通知单预警", false, SysNotificationRuleCode.IWP_UNLINKED_NOTICE);

    private final int code;

    private final String label;

    /** 流程类邮件一定有业务单号，模板必须展示单号；业务提醒的来源不一定有单号。 */
    private final boolean workflowSource;

    /** 业务提醒类邮件对应的通知规则；流程类为空。 */
    private final SysNotificationRuleCode ruleCode;

    MailType(int code, String label, boolean workflowSource, SysNotificationRuleCode ruleCode)
    {
        this.code = code;
        this.label = label;
        this.workflowSource = workflowSource;
        this.ruleCode = ruleCode;
    }

    public int getCode()
    {
        return code;
    }

    public String getLabel()
    {
        return label;
    }

    public boolean isWorkflowSource()
    {
        return workflowSource;
    }

    public SysNotificationRuleCode getRuleCode()
    {
        return ruleCode;
    }

    public static MailType fromCode(Integer code)
    {
        if (code == null)
        {
            return null;
        }
        return Arrays.stream(values()).filter(item -> item.code == code).findFirst().orElse(null);
    }

    /** 按业务通知规则编码查找邮件类型；没有对应模板的规则返回 null，登记时跳过并告警。 */
    public static MailType fromRuleCode(String ruleCode)
    {
        if (ruleCode == null)
        {
            return null;
        }
        return Arrays.stream(values()).filter(item -> item.ruleCode != null && item.ruleCode.name().equals(ruleCode))
                .findFirst().orElse(null);
    }

    public static List<Option> options()
    {
        return Arrays.stream(values()).map(item -> new Option(item.label, item.code)).toList();
    }

    public record Option(String label, int value)
    {
    }
}
