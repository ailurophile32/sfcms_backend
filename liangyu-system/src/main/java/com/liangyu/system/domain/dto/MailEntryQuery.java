package com.liangyu.system.domain.dto;

import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.enums.SysBusinessNotificationStatus;
import com.liangyu.system.enums.WorkflowTaskRecordType;
import com.liangyu.system.enums.WorkflowTaskStatus;
import lombok.AllArgsConstructor;
import lombok.Data;

/** 邮件链接入口按来源读取一行入口数据的条件；userId 为当前登录人，编码类 getter 供 SQL 引用。 */
@Data
@AllArgsConstructor
public class MailEntryQuery
{
    private Long sourceId;
    private Long userId;

    public int getTaskRecordType()
    {
        return WorkflowTaskRecordType.TASK.getCode();
    }

    public int getCcNoticeRecordType()
    {
        return WorkflowTaskRecordType.CC_NOTICE.getCode();
    }

    public int getRcaFormKey()
    {
        return BusinessFormKey.RCA.code();
    }

    public int getPendingTaskStatus()
    {
        return WorkflowTaskStatus.PENDING.getCode();
    }

    public int getActiveNotificationStatus()
    {
        return SysBusinessNotificationStatus.activeCode();
    }
}
