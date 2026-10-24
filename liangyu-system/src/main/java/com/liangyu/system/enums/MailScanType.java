package com.liangyu.system.enums;

import java.util.Arrays;

/**
 * 邮件登记器的扫描类型，编码与 sys_mail_scan_cursor.scan_type 一致。
 * 每类扫描独立推进水位，某类扫描失败不影响其他类。
 */
public enum MailScanType
{
    /** 流程待办与流程通知，按 notify_time 扫描，编码 0。 */
    WORKFLOW_TASK(0, "待办与流程通知"),
    /** 待办进入临期，按 due_soon_time 扫描，编码 1。 */
    TODO_DUE_SOON(1, "待办临期"),
    /** 待办进入逾期，按 due_time 扫描，编码 2。 */
    TODO_OVERDUE(2, "待办逾期"),
    /** 业务提醒，按 active_time 扫描，编码 3。 */
    BUSINESS_NOTIFICATION(3, "业务提醒"),
    /** 沟通留言，按接收人 notify_time 扫描，编码 4。 */
    WORKFLOW_MESSAGE(4, "沟通留言");

    private final int code;

    /** 运行状态页展示各类扫描进度时使用。 */
    private final String label;

    MailScanType(int code, String label)
    {
        this.code = code;
        this.label = label;
    }

    public String getLabel()
    {
        return label;
    }

    public int getCode()
    {
        return code;
    }

    public static MailScanType fromCode(Integer code)
    {
        if (code == null)
        {
            return null;
        }
        return Arrays.stream(values()).filter(item -> item.code == code).findFirst().orElse(null);
    }
}
