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
    WORKFLOW_TODO(0, "流程待办", Group.TODO, "流程流转到节点并生成待办时", true, null),
    /** 转办后新办理人的待办。 */
    WORKFLOW_TRANSFER(1, "转办待办", Group.TODO, "待办被转办给新办理人时", true, null),
    /** RCA 组织原因分析、纠正措施协填邀请。 */
    RCA_ASSIST(2, "意见整改单协填", Group.TODO, "发起或重新发起 意见整改单 协填邀请时", true, null),
    /** 质量监装放行附件上传协作。 */
    ATTACHMENT_COOPERATION(3, "附件上传协作", Group.TODO, "质量监装放行邀请上传附件时", true, null),
    /** 节点进入、节点完成等流程抄送。 */
    WORKFLOW_CC(4, "流程抄送", Group.NOTICE, "节点配置了抄送人且流程流转时", true, null),
    /** 厂内见证计划下达通知。 */
    ISSUE_NOTICE(5, "下达通知", Group.NOTICE, "厂内见证计划下达时", true, null),
    /** 流程办结抄送。 */
    WORKFLOW_FINISHED(6, "办结通知", Group.NOTICE, "流程办结且节点配置了办结抄送时", true, null),
    /** 流程沟通留言。 */
    WORKFLOW_MESSAGE(7, "沟通留言", Group.NOTICE, "流程沟通中有人给您留言时", true, null),
    /** 流程待办进入临期阶段。 */
    TODO_DUE_SOON(8, "待办临期", Group.REMINDER, "流程待办进入临期阶段时（通知设置“待办临期提醒”启用）", true, null),
    /** 流程待办进入逾期阶段。 */
    TODO_OVERDUE(9, "待办逾期", Group.REMINDER, "流程待办或 意见整改单 协填邀请进入逾期阶段时", true, null),
    /** 厂内见证计划到达提前通知日期。 */
    WITNESS_ADVANCE_INTERNAL(10, "见证提前通知", Group.REMINDER, "厂内见证计划到达提前通知日期时",
            false, SysNotificationRuleCode.WITNESS_ADVANCE_INTERNAL.name()),
    /** 监造协议未签订预警。 */
    AGREEMENT_UNSIGNED(11, "协议未签订预警", Group.REMINDER, "监造协议台账命中未签订预警时",
            false, SysNotificationRuleCode.AGREEMENT_UNSIGNED.name()),
    /** 电气通资料待处理提醒。 */
    DQT_UPLOAD(12, "电气通上传提醒", Group.REMINDER, "有新的电气通资料待处理时",
            false, SysNotificationRuleCode.DQT_UPLOAD.name()),
    /** 厂内见证计划未关联通知单预警。 */
    IWP_UNLINKED_NOTICE(13, "IWP未关联通知单预警", Group.REMINDER, "厂内见证计划命中未关联通知单预警时",
            false, SysNotificationRuleCode.IWP_UNLINKED_NOTICE.name()),
    /**
     * RCA 分析人员完成原因分析协填后通知当前节点办理人。它不是通知设置里的可配置规则，
     * 规则编码直接取自 SfRcaReportServiceImpl.notifyAnalysisFillCompleted 写入的 rule_code。
     */
    RCA_ANALYSIS_FILL_COMPLETED(14, "意见整改单协填完成通知", Group.NOTICE, "意见整改单 分析人员完成原因分析协填时，通知当前节点办理人",
            false, "RCA_ANALYSIS_FILL_COMPLETED"),
    /** 执行人本人保存使单条纠正措施变为已完成；每次再次完成独立通知当前节点办理人。 */
    RCA_MEASURE_FILL_COMPLETED(15, "意见整改单纠正措施完成通知", Group.NOTICE, "意见整改单 执行人完成单条纠正措施时，通知当前节点办理人",
            false, "RCA_MEASURE_FILL_COMPLETED"),
    /** 见证通知工区填写节点逾期后，只读通知监造协议台账负责人 A。 */
    WITNESS_NOTICE_AREA_OVERDUE(16, "见证通知工区逾期", Group.REMINDER, "见证通知工区填写节点进入逾期阶段时，通知负责人A",
            false, SysNotificationRuleCode.WITNESS_NOTICE_AREA_OVERDUE.name()),
    /** 工作联系单第1节点信息录入成功发起或更换事业部重提后，只读通知涉及事业部部长。 */
    WORK_CONTACT_DEPT_HEAD_NOTICE(17, "工作联系单发起通知", Group.NOTICE, "工作联系单第1节点信息录入成功发起后，通知涉及事业部负责人",
            true, null);

    private final int code;

    private final String label;

    private final Group group;

    /** 触发时机说明，模板管理页展示，与站内消息的产生时机一致。 */
    private final String trigger;

    /** 流程类邮件一定有业务单号，模板必须展示单号；业务提醒的来源不一定有单号。 */
    private final boolean workflowSource;

    /** 业务提醒类邮件对应的 sys_business_notification.rule_code；流程类为空。 */
    private final String ruleCode;

    MailType(int code, String label, Group group, String trigger, boolean workflowSource, String ruleCode)
    {
        this.code = code;
        this.label = label;
        this.group = group;
        this.trigger = trigger;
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

    public Group getGroup()
    {
        return group;
    }

    public String getTrigger()
    {
        return trigger;
    }

    public boolean isWorkflowSource()
    {
        return workflowSource;
    }

    public String getRuleCode()
    {
        return ruleCode;
    }

    /** 是否采用临期警告版式（含角标、顶部提醒条与截止时间高亮）。 */
    public boolean isWarningLayout()
    {
        return this == TODO_DUE_SOON;
    }

    /** 默认主题色：待办临期使用琥珀橙，其余模板保持品牌深蓝。 */
    public String defaultThemeColor()
    {
        return isWarningLayout() ? "#c25700" : "#1f3a68";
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
        return Arrays.stream(values()).filter(item -> ruleCode.equals(item.ruleCode))
                .findFirst().orElse(null);
    }

    public static List<Option> options()
    {
        return Arrays.stream(values())
                .map(item -> new Option(item.label, item.code, item.group.name(), item.group.getLabel())).toList();
    }

    public record Option(String label, int value, String group, String groupLabel)
    {
    }

    /** 模板管理页的分组，只用于展示，不落库；声明顺序即页面顺序。 */
    public enum Group
    {
        TODO("待办"),
        NOTICE("通知"),
        REMINDER("业务提醒");

        private final String label;

        Group(String label)
        {
            this.label = label;
        }

        public String getLabel()
        {
            return label;
        }
    }
}
