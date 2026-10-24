package com.liangyu.system.domain.dto;

import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.enums.MailScanType;
import com.liangyu.system.enums.SysBusinessNotificationStatus;
import com.liangyu.system.enums.WorkflowLogEventType;
import com.liangyu.system.enums.WorkflowTaskRecordType;
import com.liangyu.system.enums.WorkflowTaskStatus;
import java.util.Date;
import java.util.List;
import lombok.Data;

/**
 * 邮件登记器一页扫描的条件。
 * 窗口为 [fromTime, toTime]；afterTime/afterId 为上一页最后一行，用于按（时间, 主键）翻页，
 * 避免同一秒写入大量消息时分页停在原地。
 * 编码类 getter 供 SQL 引用，其中 rcaFormKey 等四项也被铃铛文案片段 taskNoticeContent 使用。
 */
@Data
public class MailScanQuery
{
    private Integer scanType;
    private Date fromTime;
    private Date toTime;
    private Date afterTime;
    private Long afterId;
    private int limit;
    /** 本类扫描可能登记的邮件类型，用于排除已登记的批次。 */
    private List<Integer> mailTypes;
    private Integer sourceType;

    public boolean isWorkflowTaskScan()
    {
        return scanType != null && scanType == MailScanType.WORKFLOW_TASK.getCode();
    }

    public boolean isDueSoonScan()
    {
        return scanType != null && scanType == MailScanType.TODO_DUE_SOON.getCode();
    }

    public boolean isOverdueScan()
    {
        return scanType != null && scanType == MailScanType.TODO_OVERDUE.getCode();
    }

    public int getTaskRecordType()
    {
        return WorkflowTaskRecordType.TASK.getCode();
    }

    public int getCcNoticeRecordType()
    {
        return WorkflowTaskRecordType.CC_NOTICE.getCode();
    }

    public int getPendingStatus()
    {
        return WorkflowTaskStatus.PENDING.getCode();
    }

    public int getActiveNotificationStatus()
    {
        return SysBusinessNotificationStatus.activeCode();
    }

    public int getTransferEventType()
    {
        return WorkflowLogEventType.TRANSFER.getCode();
    }

    public int getRcaFormKey()
    {
        return BusinessFormKey.RCA.code();
    }

    public int getInternalWitnessPlanFormKey()
    {
        return BusinessFormKey.INTERNAL_WITNESS_PLAN.code();
    }
}
