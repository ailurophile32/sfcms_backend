package com.liangyu.system.service.impl;

import com.liangyu.common.utils.DateUtils;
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
import com.liangyu.system.utils.MailFailureClassifier;
import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 邮件发送器：每轮依次做租约接管、生命周期取消、过期处理，未暂停时再领取一批发送。
 *
 * 发送不在数据库事务中进行；领取、写结果都是独立的短语句，SMTP 慢或故障时不会长时间占用连接或锁。
 * 每封发送前再按来源复核一次，避免领取后、发送前业务已处理的邮件被发出。
 */
@Slf4j
@Service
public class MailDeliveryService
{
    /** 每轮最多接管的租约过期任务数，正常情况下几乎为 0。 */
    private static final int TAKEOVER_LIMIT = 100;

    private static final String NO_EMAIL_REASON = "用户未维护邮箱";

    private static final String RECIPIENT_UNAVAILABLE_REASON = "收件人已停用或删除";

    private static final String LEASE_EXPIRED_REASON = "发送过程中断（服务重启或超时），无法确认是否已发出";

    private static final String MESSAGE_ID_FALLBACK_DOMAIN = "sfjz.local";

    private final SysMailMapper mailMapper;

    private final MailProperties properties;

    private final SmtpMailClient mailClient;

    /** SMTP 未配置的告警只在状态变化时记一次，避免每 30 秒刷日志。 */
    private volatile boolean unconfiguredWarned;

    public MailDeliveryService(SysMailMapper mailMapper, MailProperties properties, SmtpMailClient mailClient)
    {
        this.mailMapper = mailMapper;
        this.properties = properties;
        this.mailClient = mailClient;
    }

    /** 执行一轮发送，返回本轮实际发起 SMTP 发送的封数。总开关关闭时什么都不做。 */
    public int dispatch(Date now)
    {
        if (!properties.isEnabled())
        {
            return 0;
        }
        takeOverExpiredLeases(now);
        MailCancelQuery sweep = new MailCancelQuery();
        sweep.setStatuses(List.of(MailStatus.PENDING.getCode(), MailStatus.FAILED.getCode(), MailStatus.NO_EMAIL.getCode()));
        mailMapper.cancelInvalidMailTasks(sweep);
        Date createdBefore = new Date(now.getTime() - properties.getExpireHours() * 3_600_000L);
        mailMapper.expireMailTasks(waitingStatuses(), createdBefore, MailStatus.FAILED.getCode(),
                "超过" + properties.getExpireHours() + "小时未发出，已过期，不再自动发送");
        if (properties.isPaused())
        {
            return 0;
        }
        if (!mailClient.isConfigured())
        {
            if (!unconfiguredWarned)
            {
                log.warn("邮件总开关已开启，但未配置 SMTP 服务器或发件地址，邮件暂不发送");
                unconfiguredWarned = true;
            }
            return 0;
        }
        unconfiguredWarned = false;
        String lockToken = UUID.randomUUID().toString().replace("-", "");
        Date leaseUntil = new Date(now.getTime() + properties.getSendingLeaseMinutes() * 60_000L);
        int claimed = mailMapper.claimMailTasks(waitingStatuses(), MailStatus.SENDING.getCode(), lockToken, leaseUntil,
                now, Math.max(1, properties.getBatchSize()));
        if (claimed == 0)
        {
            return 0;
        }
        List<SysMailTask> tasks = mailMapper.selectClaimedMailTasks(lockToken, MailStatus.SENDING.getCode());
        int sent = 0;
        int next = 0;
        try (SmtpMailClient.Batch batch = mailClient.openBatch())
        {
            while (next < tasks.size())
            {
                Boolean connected = deliverOne(tasks.get(next++), lockToken, batch);
                if (connected == null)
                {
                    continue;
                }
                sent++;
                if (!connected)
                {
                    break;
                }
            }
        }
        finally
        {
            // 只放回还没轮到的邮件。正在处理的那封若中途出错则留在发送中，租约过期后按结果未知处理，
            // 避免 SMTP 已接受但结果没写进库时被放回队列而重复发送。
            if (next < tasks.size())
            {
                mailMapper.releaseMailTasks(tasks.subList(next, tasks.size()).stream().map(SysMailTask::getMailId).toList(),
                        lockToken, MailStatus.SENDING.getCode(), MailStatus.PENDING.getCode());
            }
        }
        return sent;
    }

    /**
     * 发送一封已领取的邮件。返回 null 表示没有发起 SMTP 发送（已取消、收件人不可用或邮箱缺失）；
     * 返回 false 表示 SMTP 连不上，调用方应停止本批。
     */
    private Boolean deliverOne(SysMailTask task, String lockToken, SmtpMailClient.Batch batch)
    {
        MailCancelQuery recheck = new MailCancelQuery();
        recheck.setStatuses(List.of(MailStatus.SENDING.getCode()));
        recheck.setMailId(task.getMailId());
        recheck.setLockToken(lockToken);
        if (mailMapper.cancelInvalidMailTasks(recheck) > 0)
        {
            return null;
        }
        MailRecipient recipient = mailMapper.selectMailRecipient(task.getRecipientUserId());
        if (recipient == null || !"0".equals(recipient.getStatus()) || !"0".equals(recipient.getDelFlag()))
        {
            finish(task, lockToken, MailStatus.CANCELLED, task.getAttemptCount(), null, null, RECIPIENT_UNAVAILABLE_REASON,
                    null, null);
            return null;
        }
        String email = recipient.getEmail() == null ? "" : recipient.getEmail().trim();
        String emailProblem = emailProblem(email);
        if (emailProblem != null)
        {
            finish(task, lockToken, MailStatus.NO_EMAIL, task.getAttemptCount(), null, email, emailProblem, null, null);
            return null;
        }
        String messageId = "<" + task.getMailId() + "." + task.getEntryKey() + "@" + messageIdDomain() + ">";
        long started = System.currentTimeMillis();
        SendOutcome outcome = batch.send(new OutgoingMail(email, task.getRecipientName(), task.getSubject(),
                task.getBodyHtml(), messageId));
        int attemptNo = (task.getAttemptCount() == null ? 0 : task.getAttemptCount()) + 1;
        recordAttempt(task, attemptNo, email, outcome, started);
        applyOutcome(task, lockToken, attemptNo, email, messageId, outcome, new Date());
        return !outcome.connectionFailure();
    }

    /** 按尝试结果更新任务：已接受、安排重试、最终失败或结果未知。 */
    private void applyOutcome(SysMailTask task, String lockToken, int attemptNo, String email, String messageId,
            SendOutcome outcome, Date finishedAt)
    {
        String response = outcome.response() == null ? "" : outcome.response();
        switch (outcome.result())
        {
            case ACCEPTED -> finish(task, lockToken, MailStatus.ACCEPTED, attemptNo, null, email,
                    MailFailureClassifier.truncate("SMTP 已接受：" + response, 500), messageId, finishedAt);
            case PERMANENT_FAILURE -> finish(task, lockToken, MailStatus.FAILED, attemptNo, null, email,
                    MailFailureClassifier.truncate(response + "（永久失败，不自动重试）", 500), null, null);
            case UNKNOWN -> finish(task, lockToken, MailStatus.UNKNOWN, attemptNo, null, email,
                    MailFailureClassifier.truncate(response + "（无法确认是否已发出，不自动重发）", 500), null, null);
            case TRANSIENT_FAILURE -> {
                Date retryAt = retryTime(attemptNo, finishedAt);
                String suffix = retryAt == null ? "（已达最大重试次数）"
                        : "（临时失败，下次重试 " + DateUtils.parseDateToStr("MM-dd HH:mm", retryAt) + "）";
                finish(task, lockToken, MailStatus.FAILED, attemptNo, retryAt, email,
                        MailFailureClassifier.truncate(response + suffix, 500), null, null);
            }
        }
    }

    /**
     * 第 attemptNo 次尝试失败后的下次发送时间：首次发送外最多再试 maxRetries 次，
     * 间隔按配置依次取，配置不足时沿用最后一个间隔；次数用完返回 null。
     */
    Date retryTime(int attemptNo, Date failedAt)
    {
        if (attemptNo > properties.getMaxRetries())
        {
            return null;
        }
        List<Integer> backoff = properties.getRetryBackoffMinutes();
        int minutes = backoff == null || backoff.isEmpty() ? 5 : backoff.get(Math.min(attemptNo, backoff.size()) - 1);
        return new Date(failedAt.getTime() + Math.max(1, minutes) * 60_000L);
    }

    /** 进程在发送途中退出时，任务停在发送中；租约过期后按结果未知处理，并补一条尝试记录说明原因。 */
    private void takeOverExpiredLeases(Date now)
    {
        for (SysMailTask task : mailMapper.selectExpiredSendingTasks(MailStatus.SENDING.getCode(), now, TAKEOVER_LIMIT))
        {
            int attemptNo = (task.getAttemptCount() == null ? 0 : task.getAttemptCount()) + 1;
            int updated = mailMapper.finishMailTask(task.getMailId(), task.getLockToken(), MailStatus.SENDING.getCode(),
                    MailStatus.UNKNOWN.getCode(), attemptNo, null, null, LEASE_EXPIRED_REASON, null, null);
            if (updated > 0)
            {
                SysMailAttempt attempt = new SysMailAttempt();
                attempt.setMailId(task.getMailId());
                attempt.setAttemptNo(attemptNo);
                attempt.setRecipientEmail(task.getRecipientEmail() == null ? "" : task.getRecipientEmail());
                attempt.setAttemptResult(MailAttemptResult.UNKNOWN.getCode());
                attempt.setResponseText(LEASE_EXPIRED_REASON);
                attempt.setStartTime(now);
                attempt.setDurationMs(0);
                mailMapper.insertMailAttempt(attempt);
            }
        }
    }

    private void recordAttempt(SysMailTask task, int attemptNo, String email, SendOutcome outcome, long started)
    {
        SysMailAttempt attempt = new SysMailAttempt();
        attempt.setMailId(task.getMailId());
        attempt.setAttemptNo(attemptNo);
        attempt.setRecipientEmail(email);
        attempt.setAttemptResult(outcome.result().getCode());
        attempt.setSmtpCode(outcome.smtpCode());
        attempt.setResponseText(MailFailureClassifier.truncate(outcome.response(), 500));
        attempt.setStartTime(new Date(started));
        attempt.setDurationMs((int) Math.min(Integer.MAX_VALUE, System.currentTimeMillis() - started));
        mailMapper.insertMailAttempt(attempt);
    }

    private void finish(SysMailTask task, String lockToken, MailStatus status, Integer attemptCount, Date nextAttemptTime,
            String email, String reason, String messageId, Date acceptedTime)
    {
        int updated = mailMapper.finishMailTask(task.getMailId(), lockToken, MailStatus.SENDING.getCode(),
                status.getCode(), attemptCount == null ? 0 : attemptCount, nextAttemptTime, email, reason, messageId,
                acceptedTime);
        if (updated == 0)
        {
            log.warn("邮件任务结果未写入，可能已被接管或人工处理 mailId={} status={}", task.getMailId(), status);
        }
    }

    /** 返回邮箱问题说明；没问题返回 null。只做格式校验，是否真实存在由 SMTP 判断。 */
    static String emailProblem(String email)
    {
        if (email == null || email.isEmpty())
        {
            return NO_EMAIL_REASON;
        }
        try
        {
            new InternetAddress(email, true).validate();
            return email.contains("@") ? null : "邮箱格式无效：" + email;
        }
        catch (AddressException e)
        {
            return "邮箱格式无效：" + email;
        }
    }

    private String messageIdDomain()
    {
        String from = properties.getFromAddress();
        int at = from == null ? -1 : from.lastIndexOf('@');
        return at >= 0 && at < from.length() - 1 ? from.substring(at + 1).trim() : MESSAGE_ID_FALLBACK_DOMAIN;
    }

    private static List<Integer> waitingStatuses()
    {
        return List.of(MailStatus.PENDING.getCode(), MailStatus.FAILED.getCode());
    }
}
