package com.liangyu.system.enums;

import java.util.Arrays;
import java.util.List;

/**
 * 单次发送尝试的结果，编码与 sys_mail_attempt.attempt_result 一致。
 * 凡是不能证明邮件未交给 SMTP 的情况都记为结果未知，避免自动重发造成重复邮件。
 */
public enum MailAttemptResult
{
    /** SMTP 返回 2xx，编码 0。 */
    ACCEPTED(0, "已接受"),
    /** 连接失败、超时或 4xx，可自动重试，编码 1。 */
    TRANSIENT_FAILURE(1, "临时失败"),
    /** 5xx 永久错误，不自动重试，编码 2。 */
    PERMANENT_FAILURE(2, "永久失败"),
    /** 正文已发出但没拿到确认，编码 3。 */
    UNKNOWN(3, "结果未知");

    private final int code;

    private final String label;

    MailAttemptResult(int code, String label)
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

    public static MailAttemptResult fromCode(Integer code)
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
