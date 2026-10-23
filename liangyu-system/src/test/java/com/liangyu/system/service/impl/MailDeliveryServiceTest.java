package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.liangyu.system.config.MailProperties;
import com.liangyu.system.domain.SysMailAttempt;
import com.liangyu.system.domain.SysMailTask;
import com.liangyu.system.domain.dto.MailCancelQuery;
import com.liangyu.system.domain.vo.MailRecipient;
import com.liangyu.system.enums.MailAttemptResult;
import com.liangyu.system.enums.MailStatus;
import com.liangyu.system.mapper.SysMailMapper;
import com.liangyu.system.service.impl.SmtpMailClient.OutgoingMail;
import com.liangyu.system.service.impl.SmtpMailClient.SendOutcome;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * 邮件发送器测试：开关与暂停、发送前复核、收件人与邮箱检查、各种发送结果的状态与重试安排、
 * SMTP 连不上时放回其余邮件、租约过期接管。
 */
class MailDeliveryServiceTest
{
    private static final Date NOW = new Date(1_790_000_000_000L);

    private SysMailMapper mapper;

    private SmtpMailClient client;

    private SmtpMailClient.Batch batch;

    private MailProperties properties;

    private MailDeliveryService service;

    @BeforeEach
    void setUp()
    {
        mapper = mock(SysMailMapper.class);
        client = mock(SmtpMailClient.class);
        batch = mock(SmtpMailClient.Batch.class);
        properties = new MailProperties();
        properties.setEnabled(true);
        properties.setFromAddress("noreply@sfjz.example.com");
        service = new MailDeliveryService(mapper, properties, client);
        when(client.isConfigured()).thenReturn(true);
        when(client.openBatch()).thenReturn(batch);
        when(mapper.selectExpiredSendingTasks(anyInt(), any(), anyInt())).thenReturn(List.of());
        when(mapper.selectMailRecipient(any())).thenReturn(recipient("zhangwei@example.com", "0", "0"));
        when(mapper.finishMailTask(any(), any(), any(), any(), any(), any(), any(), any(), any(), any())).thenReturn(1);
    }

    @Test
    void disabledDoesNothing()
    {
        properties.setEnabled(false);
        assertEquals(0, service.dispatch(NOW));
        verifyNoInteractions(mapper, client);
    }

    @Test
    void pausedStillSweepsAndExpiresButDoesNotClaim()
    {
        properties.setPaused(true);
        service.dispatch(NOW);
        verify(mapper).cancelInvalidMailTasks(argThat(query -> query.getMailId() == null
                && query.getStatuses().equals(List.of(0, 3, 5))));
        verify(mapper).expireMailTasks(eq(List.of(0, 3)), eq(new Date(NOW.getTime() - 72 * 3_600_000L)), eq(3),
                anyString());
        verify(mapper, never()).claimMailTasks(anyList(), any(), any(), any(), any(), anyInt());
    }

    @Test
    void unconfiguredSmtpDoesNotClaim()
    {
        when(client.isConfigured()).thenReturn(false);
        service.dispatch(NOW);
        verify(mapper, never()).claimMailTasks(anyList(), any(), any(), any(), any(), anyInt());
    }

    @Test
    void acceptedMailIsFinishedWithMessageIdAndAttempt()
    {
        claim(task(1L, 0));
        when(batch.send(any())).thenReturn(new SendOutcome(MailAttemptResult.ACCEPTED, 250, "250 2.0.0 Ok", false));

        assertEquals(1, service.dispatch(NOW));

        ArgumentCaptor<OutgoingMail> sent = ArgumentCaptor.forClass(OutgoingMail.class);
        verify(batch).send(sent.capture());
        assertEquals("zhangwei@example.com", sent.getValue().toAddress());
        assertEquals("<1.k1@sfjz.example.com>", sent.getValue().messageId());
        verify(mapper).finishMailTask(eq(1L), anyString(), eq(1), eq(MailStatus.ACCEPTED.getCode()), eq(1), isNull(),
                eq("zhangwei@example.com"), eq("SMTP 已接受：250 2.0.0 Ok"), eq("<1.k1@sfjz.example.com>"), any(Date.class));
        ArgumentCaptor<SysMailAttempt> attempt = ArgumentCaptor.forClass(SysMailAttempt.class);
        verify(mapper).insertMailAttempt(attempt.capture());
        assertEquals(1, attempt.getValue().getAttemptNo());
        assertEquals(MailAttemptResult.ACCEPTED.getCode(), attempt.getValue().getAttemptResult());
        assertEquals(250, attempt.getValue().getSmtpCode());
        verify(batch).close();
    }

    @Test
    void transientFailureSchedulesRetryUntilLimit()
    {
        claim(task(1L, 0), task(2L, 3));
        when(batch.send(any())).thenReturn(new SendOutcome(MailAttemptResult.TRANSIENT_FAILURE, 451, "451 later", false));

        service.dispatch(NOW);

        // 第 1 次失败：1 分钟后重试；第 4 次失败（已重试 3 次）：不再自动发送。
        verify(mapper).finishMailTask(eq(1L), anyString(), eq(1), eq(MailStatus.FAILED.getCode()), eq(1),
                argThat(next -> next != null && next.getTime() - System.currentTimeMillis() > 50_000L),
                any(), argThat(reason -> reason.startsWith("451 later（临时失败，下次重试")), isNull(), isNull());
        verify(mapper).finishMailTask(eq(2L), anyString(), eq(1), eq(MailStatus.FAILED.getCode()), eq(4), isNull(),
                any(), eq("451 later（已达最大重试次数）"), isNull(), isNull());
    }

    @Test
    void permanentAndUnknownAreNotRetried()
    {
        claim(task(1L, 0), task(2L, 0));
        when(batch.send(any()))
                .thenReturn(new SendOutcome(MailAttemptResult.PERMANENT_FAILURE, 550, "550 no such user", false))
                .thenReturn(new SendOutcome(MailAttemptResult.UNKNOWN, null, "EOF", false));

        service.dispatch(NOW);

        verify(mapper).finishMailTask(eq(1L), anyString(), eq(1), eq(MailStatus.FAILED.getCode()), eq(1), isNull(), any(),
                eq("550 no such user（永久失败，不自动重试）"), isNull(), isNull());
        verify(mapper).finishMailTask(eq(2L), anyString(), eq(1), eq(MailStatus.UNKNOWN.getCode()), eq(1), isNull(), any(),
                eq("EOF（无法确认是否已发出，不自动重发）"), isNull(), isNull());
    }

    @Test
    void recheckRecipientAndEmailHappenBeforeSending()
    {
        claim(task(1L, 0), task(2L, 0), task(3L, 0), task(4L, 0));
        when(mapper.cancelInvalidMailTasks(any())).thenAnswer(invocation -> {
            MailCancelQuery query = invocation.getArgument(0);
            return Long.valueOf(1L).equals(query.getMailId()) ? 1 : 0;
        });
        when(mapper.selectMailRecipient(any())).thenAnswer(invocation -> switch (((Long) invocation.getArgument(0)).intValue())
        {
            case 2 -> recipient("x@example.com", "1", "0");
            case 3 -> recipient("  ", "0", "0");
            default -> recipient("not-an-email", "0", "0");
        });

        assertEquals(0, service.dispatch(NOW));

        verify(batch, never()).send(any());
        verify(mapper).finishMailTask(eq(2L), anyString(), eq(1), eq(MailStatus.CANCELLED.getCode()), eq(0), isNull(),
                isNull(), eq("收件人已停用或删除"), isNull(), isNull());
        verify(mapper).finishMailTask(eq(3L), anyString(), eq(1), eq(MailStatus.NO_EMAIL.getCode()), eq(0), isNull(),
                eq(""), eq("用户未维护邮箱"), isNull(), isNull());
        verify(mapper).finishMailTask(eq(4L), anyString(), eq(1), eq(MailStatus.NO_EMAIL.getCode()), eq(0), isNull(),
                eq("not-an-email"), eq("邮箱格式无效：not-an-email"), isNull(), isNull());
        verify(mapper, never()).insertMailAttempt(any());
    }

    @Test
    void connectionFailureReleasesTheRestOfTheBatch()
    {
        claim(task(1L, 0), task(2L, 0), task(3L, 0));
        when(batch.send(any())).thenReturn(new SendOutcome(MailAttemptResult.TRANSIENT_FAILURE, null, "连接 SMTP 失败", true));

        service.dispatch(NOW);

        verify(batch, times(1)).send(any());
        verify(mapper).releaseMailTasks(eq(List.of(2L, 3L)), anyString(), eq(1), eq(0));
    }

    @Test
    void unexpectedErrorKeepsCurrentMailSendingAndReleasesOnlyUntried()
    {
        claim(task(1L, 0), task(2L, 0));
        when(batch.send(any())).thenReturn(new SendOutcome(MailAttemptResult.ACCEPTED, 250, "ok", false));
        when(mapper.finishMailTask(eq(1L), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenThrow(new IllegalStateException("db down"));

        try
        {
            service.dispatch(NOW);
        }
        catch (IllegalStateException expected)
        {
            // 写库失败向上抛给调度作业记录。
        }

        verify(mapper).releaseMailTasks(eq(List.of(2L)), anyString(), eq(1), eq(0));
    }

    @Test
    void expiredLeaseBecomesUnknownWithAttemptRecord()
    {
        properties.setPaused(true);
        SysMailTask stuck = task(9L, 1);
        stuck.setLockToken("old");
        when(mapper.selectExpiredSendingTasks(eq(1), eq(NOW), anyInt())).thenReturn(List.of(stuck));

        service.dispatch(NOW);

        verify(mapper).finishMailTask(eq(9L), eq("old"), eq(1), eq(MailStatus.UNKNOWN.getCode()), eq(2), isNull(), isNull(),
                eq("发送过程中断（服务重启或超时），无法确认是否已发出"), isNull(), isNull());
        ArgumentCaptor<SysMailAttempt> attempt = ArgumentCaptor.forClass(SysMailAttempt.class);
        verify(mapper).insertMailAttempt(attempt.capture());
        assertEquals(2, attempt.getValue().getAttemptNo());
        assertEquals(MailAttemptResult.UNKNOWN.getCode(), attempt.getValue().getAttemptResult());
    }

    @Test
    void retryScheduleFollowsConfiguredBackoff()
    {
        Date failedAt = new Date(0L);
        assertEquals(60_000L, service.retryTime(1, failedAt).getTime());
        assertEquals(5 * 60_000L, service.retryTime(2, failedAt).getTime());
        assertEquals(30 * 60_000L, service.retryTime(3, failedAt).getTime());
        assertNull(service.retryTime(4, failedAt));
        properties.setMaxRetries(5);
        assertEquals(30 * 60_000L, service.retryTime(5, failedAt).getTime(), "间隔不足时沿用最后一个");
    }

    @Test
    void emailFormatCheck()
    {
        assertNull(MailDeliveryService.emailProblem("zhang.wei@sfjz-example.com"));
        assertEquals("用户未维护邮箱", MailDeliveryService.emailProblem(""));
        assertTrue(MailDeliveryService.emailProblem("a b@example.com").startsWith("邮箱格式无效"));
        assertTrue(MailDeliveryService.emailProblem("plain").startsWith("邮箱格式无效"));
    }

    private void claim(SysMailTask... tasks)
    {
        when(mapper.claimMailTasks(anyList(), any(), any(), any(), any(), anyInt())).thenReturn(tasks.length);
        when(mapper.selectClaimedMailTasks(anyString(), eq(MailStatus.SENDING.getCode())))
                .thenReturn(new ArrayList<>(List.of(tasks)));
    }

    private static SysMailTask task(Long id, int attempts)
    {
        SysMailTask task = new SysMailTask();
        task.setMailId(id);
        task.setEntryKey("k" + id);
        task.setRecipientUserId(id);
        task.setRecipientName("张伟");
        task.setSubject("标题");
        task.setBodyHtml("<p>正文</p>");
        task.setAttemptCount(attempts);
        task.setMailStatus(MailStatus.SENDING.getCode());
        return task;
    }

    private static MailRecipient recipient(String email, String status, String delFlag)
    {
        MailRecipient recipient = new MailRecipient();
        recipient.setEmail(email);
        recipient.setStatus(status);
        recipient.setDelFlag(delFlag);
        return recipient;
    }
}
