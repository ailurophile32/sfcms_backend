package com.liangyu.system.service.impl;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Collection;
import java.util.Comparator;
import java.util.HexFormat;

/**
 * 通知规则的确定性日期与幂等键计算器。
 *
 * <p>提前量统一按自然日扣减；该类不访问数据库，供保存校准和Quartz派发共用。</p>
 */
public final class SysNotificationRuleEngine
{
    public static final int DEADLINE_STAGE_NORMAL = 0;
    public static final int DEADLINE_STAGE_SOON = 1;
    public static final int DEADLINE_STAGE_OVERDUE = 2;

    private SysNotificationRuleEngine()
    {
    }

    /** 从基准日期向前扣减自然日。 */
    public static LocalDate subtractDays(LocalDate baseDate, int days)
    {
        if (baseDate == null)
        {
            return null;
        }
        if (days < 0)
        {
            throw new IllegalArgumentException("自然日提前量不能小于0");
        }
        return baseDate.minusDays(days);
    }

    /** 计算工区确认待办的可见时刻；0天表示提前通知日期当天按规则通知时间可见。 */
    public static LocalDateTime areaConfirmTrigger(LocalDate noticeDate, int days, LocalTime sendTime)
    {
        LocalDate triggerDate = subtractDays(noticeDate, days);
        return triggerDate == null ? null : triggerDate.atTime(sendTime == null ? LocalTime.MIDNIGHT : sendTime);
    }

    /** 计算流程待办逾期开始时间；待办发出当天不计入办理时限。 */
    public static LocalDateTime workflowTaskDueTime(LocalDateTime notifyTime, int deadlineDays)
    {
        if (notifyTime == null || deadlineDays <= 0)
        {
            return null;
        }
        return notifyTime.toLocalDate().plusDays(deadlineDays + 1L).atStartOfDay();
    }

    /** 计算流程待办临期开始时间；N 大于等于办理时限时发出即临期。 */
    public static LocalDateTime workflowTaskDueSoonTime(LocalDateTime notifyTime, LocalDateTime dueTime,
            int deadlineDays, int advanceDays, boolean enabled)
    {
        if (!enabled || notifyTime == null || dueTime == null || deadlineDays <= 0 || advanceDays <= 0)
        {
            return null;
        }
        if (advanceDays >= deadlineDays)
        {
            return notifyTime;
        }
        return dueTime.minusDays(advanceDays);
    }

    /** 按当前时间、临期开始和逾期开始时间派生待办阶段。 */
    public static int workflowTaskDeadlineStage(LocalDateTime now, LocalDateTime dueTime, LocalDateTime dueSoonTime)
    {
        if (now == null)
        {
            return DEADLINE_STAGE_NORMAL;
        }
        if (dueTime != null && !now.isBefore(dueTime))
        {
            return DEADLINE_STAGE_OVERDUE;
        }
        if (dueSoonTime != null && !now.isBefore(dueSoonTime))
        {
            return DEADLINE_STAGE_SOON;
        }
        return DEADLINE_STAGE_NORMAL;
    }

    /**
     * 构造一次工号聚合下达的稳定业务键。
     *
     * <p>计划ID先排序再摘要，使同一批计划的重试与传入顺序无关。</p>
     */
    public static String aggregateBusinessKey(String jobNo, Collection<Long> planIds, int nodeRound)
    {
        String plans = planIds == null ? "" : planIds.stream()
                .filter(java.util.Objects::nonNull)
                .sorted(Comparator.naturalOrder())
                .map(String::valueOf)
                .collect(java.util.stream.Collectors.joining(","));
        String raw = String.valueOf(jobNo) + "|" + nodeRound + "|" + plans;
        try
        {
            return "IWP_JOB:" + HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8)));
        }
        catch (NoSuchAlgorithmException e)
        {
            throw new IllegalStateException("SHA-256算法不可用", e);
        }
    }
}
