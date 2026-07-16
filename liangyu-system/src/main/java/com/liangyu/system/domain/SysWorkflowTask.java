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
    /** 0 为正常办理任务，1 为历史迁移基线。 */
    private Integer recordType;
    /** 节点办理轮次，退回后再次进入同一节点会创建新轮次任务。 */
    private Integer nodeRound;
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
    private String actionCode;
    private String opinion;
    private String toNodeCode;
    private String toNodeName;
    private Date operateTime;
    private Date notifyTime;
    /** 顶部通知阅读状态：0 未读、1 已读。 */
    private Integer readStatus;
    private Date readTime;
    private String flowName;
    private Integer formKey;
    private String formName;
    private Long businessId;
    private String businessNo;
    /** 待办点击后跳转的后端菜单路径，不持久化到任务表。 */
    private String formPath;
    private String projectName;
    private String jobNo;
    private Date dueTime;
    private Boolean overdue;
    private String noticeContent;
    /** 页面查询范围：todo 待办、notice 通知、done 已办。 */
    private String scope;
    /** 页面搜索关键字，仅用于查询，不持久化到任务表。 */
    private String filter;
    /** 是否只查询未读通知。 */
    private Boolean unreadOnly;
    /** 是否只查询逾期待办。 */
    private Boolean overdueOnly;
    private Integer todoTotal;
    private Integer unreadTotal;
    private Integer overdueTotal;
    private Integer doneThisMonth;
    /** 本月完成率：本月已办 /（本月已办 + 本月待办）的整数百分比。 */
    private Integer completionRate;
    private String delFlag;
}
