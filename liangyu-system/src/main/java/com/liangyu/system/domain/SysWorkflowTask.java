package com.liangyu.system.domain;

import com.liangyu.common.core.domain.BaseEntity;
import java.util.Date;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 流程节点分配给具体用户的待办任务，同时保留已办、退回和取消历史。 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SysWorkflowTask extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long taskId;
    private Long instanceId;
    /** 0 为正常办理任务，1 为历史迁移基线，2 为抄送通知。 */
    private Integer recordType;
    /** 节点办理轮次，退回后再次进入同一节点会创建新轮次任务。 */
    private Integer nodeRound;
    /** RCA 分析邀请批次；0 为历史或非分析邀请任务。 */
    private Long rcaAnalysisBatchId = 0L;
    private Integer nodeIndex;
    private String nodeCode;
    private String nodeName;
    /** 0 或签、1 会签。 */
    private Integer signMode;
    private Long assigneeUserId;
    private String assigneeUserName;
    private Long assigneeRoleId;
    private String assigneeRoleName;
    /** 任务状态使用 WorkflowTaskStatus 数值编码。 */
    private Integer taskStatus;
    /** 任务状态展示文案，由服务端枚举生成，不持久化。 */
    public String getTaskStatusLabel()
    {
        return com.liangyu.system.enums.WorkflowTaskStatus.labelOf(taskStatus);
    }
    private String actionCode;
    /** 动作中文名由服务层按流程动作枚举生成，不持久化。 */
    private String actionLabel;
    private String opinion;
    private String toNodeCode;
    private String toNodeName;
    private Date operateTime;
    private Date notifyTime;
    /** 0 为等待通知时刻，1 为已激活并可在待办中展示。 */
    private Integer notifyStatus;
    /** 是否展示待办及发送提醒（0否 1是）；不参与办理权限判定。 */
    private Integer noticeEnabled;
    /** 顶部通知阅读状态：0 未读、1 已读。 */
    private Integer readStatus;
    private Date readTime;
    private String flowName;
    /** 业务表单编码，冗余自流程实例用于待办统计。 */
    private Integer formKey;
    private String formName;
    private Long businessId;
    private String businessNo;
    /** 批次标记仅用于逐单待办展示，不改变任务身份与统计。 */
    private String batchId;
    /** 待办所属业务菜单组件，用于前端按当前菜单树解析真实路由。 */
    private String formComponent;
    /** 待办所属业务菜单权限，用于前端按当前菜单树解析真实路由。 */
    private String formPerms;
    /** 待办点击后跳转的后端菜单路径，不持久化到任务表。 */
    private String formPath;
    private String projectName;
    private String jobNo;
    /** 逾期开始时间，按待办发出时间和节点 deadlineDays 派生。 */
    private Date dueTime;
    /** 临期开始时间，按待办发出时间、节点 deadlineDays 和通知设置提前天数派生。 */
    private Date dueSoonTime;
    /** 0 未临期、1 临期、2 逾期。 */
    private Integer deadlineRemindStage;
    private Boolean overdue;
    private String noticeContent;
    private String noticeSource;
    private Long noticeId;
    private Long messageRecipientId;
    /** 仅沟通事项使用的办理状态，不能据此授予流程办理权限。 */
    private Integer handleStatus;
    private String handleStatusLabel;
    private Date handleTime;
    private Long replyMessageId;
    private String senderUserName;
    private String content;
    /** 本次任务办理附件；沟通待办查询时为对应留言附件。 */
    private String attachmentJson;
    /** 当前待办由驳回或回退生成时，展示上一轮操作的动作与办理意见。 */
    private String returnActionCode;
    private String returnActionLabel;
    private String returnReason;
    /** 页面查询范围：todo 待办、notice 通知、done 已办。 */
    private String scope;
    /** 页面搜索关键字，仅用于查询，不持久化到任务表。 */
    private String filter;
    /** 工作台优先级筛选：high 使用逾期派生，normal 使用未逾期派生。 */
    private String priority;
    /** 是否只查询未读通知。 */
    private Boolean unreadOnly;
    /** 是否只查询逾期待办。 */
    private Boolean overdueOnly;
    /** 截止状态筛选：dueSoon 临期、overdue 逾期。 */
    private String deadlineFilter;
    /** 见证计划临期列表中的部件名称。 */
    private String componentName;
    /** 见证计划临期列表中的计划见证日期。 */
    private Date plannedWitnessDate;
    /** 见证计划临期列表中的提前通知日期，仅展示，不参与临期判断。 */
    private Date noticeDate;
    private String planStatusLabel;
    private String ownerName;
    private Integer todoTotal;
    /** 未读待办数，用于铃铛角标展示（已读待办不计入角标，但仍在待办列表中）。 */
    private Integer unreadTodoTotal;
    private Integer unreadTotal;
    private Integer overdueTotal;
    private Integer todayWitnessTotal;
    private Integer todayOnsiteWitnessTotal;
    private Integer doneThisMonth;
    /** 全部已办数，与我的已办列表总数保持同一统计口径。 */
    private Integer doneTotal;
    /** 本月完成率：本月已办 /（本月已办 + 本月待办）的整数百分比。 */
    private Integer completionRate;
    /** 见证完成率：本月已完成见证业务记录 / 本月有效见证业务记录的整数百分比。 */
    private Integer witnessCompletionRate;
    /** 本月见证完成率减上月见证完成率的百分点差。 */
    private Integer witnessCompletionRateMom;
    private Integer openRcaTotal;
    /** 今日新增待办数减昨日新增待办数。 */
    private Integer todoNewDeltaYesterday;
    private String delFlag;
}
