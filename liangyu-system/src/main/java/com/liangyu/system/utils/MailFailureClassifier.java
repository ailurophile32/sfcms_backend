package com.liangyu.system.utils;

import com.liangyu.system.enums.MailAttemptResult;
import jakarta.mail.MessagingException;
import org.eclipse.angus.mail.smtp.SMTPAddressFailedException;
import org.eclipse.angus.mail.smtp.SMTPSendFailedException;
import org.eclipse.angus.mail.smtp.SMTPSenderFailedException;

/**
 * 把一次发送失败归类为临时失败、永久失败或结果未知。
 *
 * 原则：服务器明确拒绝的按返回码判断（4xx 临时、5xx 永久）；没有返回码的 I/O 异常，
 * 若服务器此前已接受 DATA（正文已开始传输），就无法证明邮件未被接受，记为结果未知、不自动重发；
 * 其余 I/O 异常发生在正文之前，邮件肯定没有发出，记为临时失败。
 */
public final class MailFailureClassifier
{
    private static final int MAX_CHAIN_DEPTH = 10;

    private MailFailureClassifier()
    {
    }

    public record Failure(MailAttemptResult result, Integer smtpCode)
    {
    }

    /**
     * @param error 发送阶段抛出的异常
     * @param dataStarted 服务器是否已接受 DATA、正文开始传输（见 TrackingSmtpTransport）
     */
    public static Failure classify(Exception error, boolean dataStarted)
    {
        Integer code = smtpCode(error);
        if (code != null && code >= 400 && code < 500)
        {
            return new Failure(MailAttemptResult.TRANSIENT_FAILURE, code);
        }
        if (code != null && code >= 500)
        {
            return new Failure(MailAttemptResult.PERMANENT_FAILURE, code);
        }
        if (dataStarted)
        {
            return new Failure(MailAttemptResult.UNKNOWN, null);
        }
        return new Failure(MailAttemptResult.TRANSIENT_FAILURE, code);
    }

    /** 沿 MessagingException 的嵌套异常和 cause 链查找服务器返回码。 */
    static Integer smtpCode(Throwable error)
    {
        Throwable current = error;
        for (int depth = 0; current != null && depth < MAX_CHAIN_DEPTH; depth++)
        {
            if (current instanceof SMTPAddressFailedException address)
            {
                return address.getReturnCode();
            }
            if (current instanceof SMTPSenderFailedException sender)
            {
                return sender.getReturnCode();
            }
            if (current instanceof SMTPSendFailedException send)
            {
                return send.getReturnCode();
            }
            Throwable next = current instanceof MessagingException messaging && messaging.getNextException() != null
                    ? messaging.getNextException() : current.getCause();
            current = next == current ? null : next;
        }
        return null;
    }

    /** 记录到尝试表的响应摘要：单行、不含堆栈，最长 500 字符。 */
    public static String summary(Throwable error)
    {
        StringBuilder text = new StringBuilder();
        Throwable current = error;
        for (int depth = 0; current != null && depth < 3; depth++)
        {
            if (!text.isEmpty())
            {
                text.append("；");
            }
            text.append(current.getClass().getSimpleName());
            if (current.getMessage() != null)
            {
                text.append(": ").append(current.getMessage());
            }
            Throwable next = current instanceof MessagingException messaging && messaging.getNextException() != null
                    ? messaging.getNextException() : current.getCause();
            current = next == current ? null : next;
        }
        return truncate(text.toString().replaceAll("[\\r\\n]+", " "), 500);
    }

    public static String truncate(String text, int maxLength)
    {
        if (text == null || text.length() <= maxLength)
        {
            return text;
        }
        return text.substring(0, maxLength);
    }
}
