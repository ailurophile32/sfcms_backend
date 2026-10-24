package com.liangyu.system.enums;

import java.util.Arrays;

/**
 * 邮件任务的站内消息来源，编码与 sys_mail_task.source_type 一致。
 * source_id 按来源分别指向 task_id、notification_id、recipient_id。
 */
public enum MailSourceType
{
    /** sys_workflow_task 中的待办或通知型记录，编码 0。 */
    WORKFLOW_TASK(0),
    /** sys_business_notification 业务提醒，编码 1。 */
    BUSINESS_NOTIFICATION(1),
    /** sys_workflow_message_recipient 沟通留言接收人，编码 2。 */
    WORKFLOW_MESSAGE(2);

    private final int code;

    MailSourceType(int code)
    {
        this.code = code;
    }

    public int getCode()
    {
        return code;
    }

    public static MailSourceType fromCode(Integer code)
    {
        if (code == null)
        {
            return null;
        }
        return Arrays.stream(values()).filter(item -> item.code == code).findFirst().orElse(null);
    }
}
