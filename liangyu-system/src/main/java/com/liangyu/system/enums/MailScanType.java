package com.liangyu.system.enums;

/**
 * 邮件登记器的扫描类型，编码与 sys_mail_scan_cursor.scan_type 一致。
 * 每类扫描独立推进水位，某类扫描失败不影响其他类。
 */
public enum MailScanType
{
    /** 流程待办与流程通知，按 notify_time 扫描，编码 0。 */
    WORKFLOW_TASK(0),
    /** 待办进入临期，按 due_soon_time 扫描，编码 1。 */
    TODO_DUE_SOON(1),
    /** 待办进入逾期，按 due_time 扫描，编码 2。 */
    TODO_OVERDUE(2),
    /** 业务提醒，按 active_time 扫描，编码 3。 */
    BUSINESS_NOTIFICATION(3),
    /** 沟通留言，按接收人 notify_time 扫描，编码 4。 */
    WORKFLOW_MESSAGE(4);

    private final int code;

    MailScanType(int code)
    {
        this.code = code;
    }

    public int getCode()
    {
        return code;
    }
}
