package com.liangyu.system.enums;

import java.util.Arrays;
import java.util.List;

/**
 * 邮件任务状态，编码与 sys_mail_task.mail_status 一致。
 * “SMTP 已接受”只表示交给了邮件服务器，不代表已送达或已阅读。
 */
public enum MailStatus
{
    /** 等待领取发送，编码 0。 */
    PENDING(0, "待发送"),
    /** 已被调度领取、正在发送，编码 1。 */
    SENDING(1, "发送中"),
    /** SMTP 服务器已接受，编码 2。 */
    ACCEPTED(2, "SMTP已接受"),
    /** 发送失败；next_attempt_time 不为空时仍会自动重试，编码 3。 */
    FAILED(3, "发送失败"),
    /** 无法确认 SMTP 是否已接受，不自动重发，编码 4。 */
    UNKNOWN(4, "结果未知"),
    /** 收件人未维护或维护了无效邮箱，编码 5。 */
    NO_EMAIL(5, "邮箱缺失"),
    /** 来源失效或人工取消，编码 6。 */
    CANCELLED(6, "已取消");

    private final int code;

    private final String label;

    MailStatus(int code, String label)
    {
        this.code = code;
        this.label = label;
    }

    public int getCode()
    {
        return code;
    }

    public String getLabel()
    {
        return label;
    }

    public static MailStatus fromCode(Integer code)
    {
        if (code == null)
        {
            return null;
        }
        return Arrays.stream(values()).filter(item -> item.code == code).findFirst().orElse(null);
    }

    public static List<Option> options()
    {
        return Arrays.stream(values()).map(item -> new Option(item.label, item.code)).toList();
    }

    public record Option(String label, int value)
    {
    }
}
