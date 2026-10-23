package com.liangyu.system.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.liangyu.system.enums.MailAttemptResult;
import com.liangyu.system.utils.MailFailureClassifier.Failure;
import jakarta.mail.Address;
import jakarta.mail.MessagingException;
import jakarta.mail.SendFailedException;
import jakarta.mail.internet.InternetAddress;
import java.net.SocketTimeoutException;
import org.eclipse.angus.mail.smtp.SMTPAddressFailedException;
import org.eclipse.angus.mail.smtp.SMTPSendFailedException;
import org.eclipse.angus.mail.smtp.SMTPSenderFailedException;
import org.junit.jupiter.api.Test;

/** 发送失败分类：服务器明确拒绝按返回码，正文开始后的 I/O 中断记为结果未知。 */
class MailFailureClassifierTest
{
    @Test
    void recipientRejectionsUseReturnCode() throws Exception
    {
        InternetAddress to = new InternetAddress("a@example.com");
        SendFailedException permanent = new SendFailedException("Invalid Addresses", new SMTPAddressFailedException(
                to, "RCPT TO:<a@example.com>", 550, "550 5.1.1 Mailbox not found"));
        assertEquals(new Failure(MailAttemptResult.PERMANENT_FAILURE, 550), MailFailureClassifier.classify(permanent, false));

        SendFailedException temporary = new SendFailedException("Invalid Addresses", new SMTPAddressFailedException(
                to, "RCPT TO:<a@example.com>", 451, "451 4.3.0 Try again later"));
        assertEquals(new Failure(MailAttemptResult.TRANSIENT_FAILURE, 451), MailFailureClassifier.classify(temporary, false));
    }

    @Test
    void finalDataReplyAndSenderRejectionUseReturnCode() throws Exception
    {
        SMTPSendFailedException rejected = new SMTPSendFailedException(".", 554, "554 5.7.1 Message rejected", null,
                new Address[0], new Address[0], new Address[0]);
        // 即使正文已经开始传输，服务器已明确给出最终拒绝，仍按 5xx 处理。
        assertEquals(new Failure(MailAttemptResult.PERMANENT_FAILURE, 554), MailFailureClassifier.classify(rejected, true));

        SMTPSenderFailedException sender = new SMTPSenderFailedException(new InternetAddress("from@example.com"),
                "MAIL FROM", 421, "421 Service not available");
        assertEquals(new Failure(MailAttemptResult.TRANSIENT_FAILURE, 421), MailFailureClassifier.classify(sender, false));
    }

    @Test
    void ioFailureAfterDataStartIsUnknownOtherwiseTransient()
    {
        MessagingException afterData = new MessagingException("Exception reading response", new SocketTimeoutException("Read timed out"));
        assertEquals(new Failure(MailAttemptResult.UNKNOWN, null), MailFailureClassifier.classify(afterData, true));

        MessagingException beforeData = new MessagingException("Can't send command to SMTP host", new SocketTimeoutException("x"));
        assertEquals(new Failure(MailAttemptResult.TRANSIENT_FAILURE, null), MailFailureClassifier.classify(beforeData, false));
    }

    @Test
    void summaryIsSingleLineWithoutStackAndBounded()
    {
        MessagingException error = new MessagingException("first\r\nline", new SocketTimeoutException("Read timed out"));
        String summary = MailFailureClassifier.summary(error);
        assertFalse(summary.contains("\n"));
        assertTrue(summary.startsWith("MessagingException: first line"));
        assertTrue(summary.contains("SocketTimeoutException: Read timed out"));
        assertFalse(summary.contains("\tat "));
        assertEquals(500, MailFailureClassifier.summary(new MessagingException("x".repeat(800))).length());
        assertNull(MailFailureClassifier.smtpCode(new RuntimeException("no smtp")));
    }
}
