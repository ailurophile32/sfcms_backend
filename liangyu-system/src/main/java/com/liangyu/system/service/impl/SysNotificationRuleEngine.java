package com.liangyu.system.service.impl;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Collection;
import java.util.Comparator;
import java.util.HexFormat;

/**
 * 通知规则的确定性日期与幂等键计算器。
 *
 * <p>工作日按当前业务口径仅排除周六、周日；该类不访问数据库，供保存校准和Quartz派发共用。</p>
 */
public final class SysNotificationRuleEngine
{
    private SysNotificationRuleEngine()
    {
    }

    /** 从基准日期向前扣减工作日；基准落在周末时先回退到最近工作日。 */
    public static LocalDate subtractWeekdays(LocalDate baseDate, int workDays)
    {
        if (baseDate == null)
        {
            return null;
        }
        if (workDays < 0)
        {
            throw new IllegalArgumentException("工作日提前量不能小于0");
        }
        LocalDate result = baseDate;
        while (isWeekend(result))
        {
            result = result.minusDays(1);
        }
        int remaining = workDays;
        while (remaining > 0)
        {
            result = result.minusDays(1);
            if (!isWeekend(result))
            {
                remaining--;
            }
        }
        return result;
    }

    /** 计算工区确认待办的可见时刻；0天表示调用时立即可见，其余按计划提前通知日期倒推。 */
    public static LocalDateTime areaConfirmTrigger(LocalDate noticeDate, int workDays, LocalTime sendTime)
    {
        if (noticeDate != null && workDays == 0)
        {
            return LocalDateTime.now();
        }
        LocalDate triggerDate = subtractWeekdays(noticeDate, workDays);
        return triggerDate == null ? null : triggerDate.atTime(sendTime == null ? LocalTime.MIDNIGHT : sendTime);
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

    private static boolean isWeekend(LocalDate date)
    {
        DayOfWeek day = date.getDayOfWeek();
        return day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY;
    }
}
