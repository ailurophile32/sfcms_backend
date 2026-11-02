package com.liangyu.system.utils;

import java.time.LocalDate;
import java.time.YearMonth;

/** 图表统一统计期间：上月26日至本月25日，统计年由这十二个统计月组成。 */
public final class SfStatisticsPeriod
{
    private SfStatisticsPeriod() { }

    /** 实际业务日期归属的统计年月；26日起进入下一统计月，跨年同样处理。 */
    public static YearMonth monthOf(LocalDate date)
    {
        YearMonth month = YearMonth.from(date);
        return date.getDayOfMonth() >= 26 ? month.plusMonths(1) : month;
    }

    /** 统计月首日（含），不依赖自然月天数。 */
    public static LocalDate begin(int year, int month)
    {
        return LocalDate.of(year, month, 26).minusMonths(1);
    }

    /** 统计月末日（含）；时间戳查询应以次日零点为排他上界。 */
    public static LocalDate end(int year, int month)
    {
        return LocalDate.of(year, month, 25);
    }

    /** 统计年首日（含），也是年累计的起点。 */
    public static LocalDate yearBegin(int year)
    {
        return begin(year, 1);
    }

    /** 汇总与下钻共用归期判定；月份为空表示全年，累计从统计年首月开始，缺失日期不归期。 */
    public static boolean contains(LocalDate date, int year, Integer month, boolean cumulative)
    {
        if (date == null) return false;
        YearMonth period = monthOf(date);
        return period.getYear() == year && (month == null
                || (cumulative ? period.getMonthValue() <= month : period.getMonthValue() == month));
    }
}
