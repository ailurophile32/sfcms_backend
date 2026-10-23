package com.liangyu.system.domain.dto;

import com.liangyu.system.enums.MailSourceType;
import com.liangyu.system.enums.MailStatus;
import com.liangyu.system.enums.MailType;
import com.liangyu.system.enums.SysBusinessNotificationStatus;
import com.liangyu.system.enums.WorkflowTaskStatus;
import java.util.List;
import lombok.Data;

/**
 * 取消“来源已失效”的未发邮件的条件。statuses 指定处理哪些状态的任务；
 * mailId 和 lockToken 同时给出时只复核这一封已领取的邮件。编码类 getter 供 SQL 引用。
 */
@Data
public class MailCancelQuery
{
    private List<Integer> statuses;
    private Long mailId;
    private String lockToken;

    public int getCancelledStatus()
    {
        return MailStatus.CANCELLED.getCode();
    }

    public int getWorkflowTaskSource()
    {
        return MailSourceType.WORKFLOW_TASK.getCode();
    }

    public int getBusinessNotificationSource()
    {
        return MailSourceType.BUSINESS_NOTIFICATION.getCode();
    }

    public int getWorkflowMessageSource()
    {
        return MailSourceType.WORKFLOW_MESSAGE.getCode();
    }

    public int getPendingTaskStatus()
    {
        return WorkflowTaskStatus.PENDING.getCode();
    }

    public int getDueSoonMailType()
    {
        return MailType.TODO_DUE_SOON.getCode();
    }

    public int getOverdueMailType()
    {
        return MailType.TODO_OVERDUE.getCode();
    }

    public int getActiveNotificationStatus()
    {
        return SysBusinessNotificationStatus.activeCode();
    }
}
