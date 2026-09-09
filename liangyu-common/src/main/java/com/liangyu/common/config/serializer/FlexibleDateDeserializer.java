package com.liangyu.common.config.serializer;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.Date;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;

/**
 * 常用年月日格式反序列化器。
 *
 * 功能职责：兼容四位或两位年份、非补零月日以及横线、斜线、点号和中文年月日分隔符。
 * 输入：年在前的日期文本；输出：按请求时区零点生成的 Date。
 * 约束：两位年份按 2000 至 2099 年解释，不猜测月/日/年等存在歧义的顺序。
 */
public class FlexibleDateDeserializer extends ValueDeserializer<Date>
{
    private static final Pattern COMPACT_DATE_PATTERN =
        Pattern.compile("^(\\d{4})(\\d{2})(\\d{2})$");

    private static final Pattern DATE_ONLY_PATTERN =
        Pattern.compile("^(\\d{2}|\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})$");

    private static final Pattern DATE_TIME_PATTERN =
        Pattern.compile("^(\\d{2}|\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})[ T](\\d{1,2}):(\\d{1,2})(?::(\\d{1,2}))?$");

    private static final DateTimeFormatter LEGACY_DATE_TIME_FORMATTER =
        DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss").withResolverStyle(ResolverStyle.STRICT);

    /**
     * 将页面或 Excel 中常见的年/月/日文本转换为 Date。
     *
     * @param value 日期文本，空文本返回 null
     * @param zoneId 生成 Date 时采用的时区，为空时使用系统默认时区
     * @return 转换后的日期
     * @throws DateTimeException 日期格式或日历日期无效
     */
    public static Date parse(String value, ZoneId zoneId)
    {
        if (value == null)
        {
            return null;
        }
        String text = value.trim();
        if (text.isEmpty())
        {
            return null;
        }

        ZoneId effectiveZoneId = zoneId == null ? ZoneId.systemDefault() : zoneId;

        // 兼容 8 位紧凑纯数字：20260531
        Matcher compactMatcher = COMPACT_DATE_PATTERN.matcher(text);
        if (compactMatcher.matches())
        {
            int year = Integer.parseInt(compactMatcher.group(1));
            int month = Integer.parseInt(compactMatcher.group(2));
            int day = Integer.parseInt(compactMatcher.group(3));
            LocalDate date = LocalDate.of(year, month, day);
            return Date.from(date.atStartOfDay(effectiveZoneId).toInstant());
        }

        // 中文单位与分隔符混排归一化，支持如 2026年/5月/31日、26年/5月/31日、2026年5月31日
        String normalized = text.replace("日", "");
        normalized = normalized.replaceAll("年[/._-]?", "-");
        normalized = normalized.replaceAll("月[/._-]?", "-");
        normalized = normalized.replaceAll("-+", "-");

        Matcher matcher = DATE_ONLY_PATTERN.matcher(normalized);
        if (matcher.matches())
        {
            int year = Integer.parseInt(matcher.group(1));
            if (matcher.group(1).length() == 2)
            {
                year += 2000;
            }
            LocalDate date = LocalDate.of(
                year,
                Integer.parseInt(matcher.group(2)),
                Integer.parseInt(matcher.group(3)));
            return Date.from(date.atStartOfDay(effectiveZoneId).toInstant());
        }

        Matcher dateTimeMatcher = DATE_TIME_PATTERN.matcher(normalized);
        if (dateTimeMatcher.matches())
        {
            int year = Integer.parseInt(dateTimeMatcher.group(1));
            if (dateTimeMatcher.group(1).length() == 2)
            {
                year += 2000;
            }
            LocalDate date = LocalDate.of(
                year,
                Integer.parseInt(dateTimeMatcher.group(2)),
                Integer.parseInt(dateTimeMatcher.group(3)));
            int hour = Integer.parseInt(dateTimeMatcher.group(4));
            int minute = Integer.parseInt(dateTimeMatcher.group(5));
            String secondStr = dateTimeMatcher.group(6);
            int second = secondStr != null ? Integer.parseInt(secondStr) : 0;
            LocalTime time = java.time.LocalTime.of(hour, minute, second);
            return Date.from(LocalDateTime.of(date, time).atZone(effectiveZoneId).toInstant());
        }

        LocalDateTime dateTime = LocalDateTime.parse(text, LEGACY_DATE_TIME_FORMATTER);
        return Date.from(dateTime.atZone(effectiveZoneId).toInstant());
    }

    /**
     * 判断文本是否符合年月日/日期时间的基础结构（用于区分结构匹配但日历非法的输入与非日期输入）。
     *
     * @param value 待检测的字符串
     * @return 若符合紧凑纯数字、分隔符或中文年月日格式返回 true，否则返回 false
     */
    public static boolean isDatePatternMatched(String value)
    {
        if (value == null)
        {
            return false;
        }
        String text = value.trim();
        if (text.isEmpty())
        {
            return false;
        }
        if (COMPACT_DATE_PATTERN.matcher(text).matches())
        {
            return true;
        }
        String normalized = text.replace("日", "");
        normalized = normalized.replaceAll("年[/._-]?", "-");
        normalized = normalized.replaceAll("月[/._-]?", "-");
        normalized = normalized.replaceAll("-+", "-");
        return DATE_ONLY_PATTERN.matcher(normalized).matches()
            || DATE_TIME_PATTERN.matcher(normalized).matches();
    }

    /**
     * 将常用年月日文本或项目原有日期时间文本转换为 Date，无效日期交由 Jackson 返回明确错误。
     */
    @Override
    public Date deserialize(JsonParser parser, DeserializationContext context) throws JacksonException
    {
        String value = parser.getValueAsString();
        if (value == null)
        {
            return (Date) context.handleUnexpectedToken(Date.class, parser);
        }
        try
        {
            return parse(value, context.getTimeZone().toZoneId());
        }
        catch (DateTimeException e)
        {
            return invalidDate(context, value);
        }
    }

    private Date invalidDate(DeserializationContext context, String value) throws JacksonException
    {
        return (Date) context.handleWeirdStringValue(Date.class, value,
            "日期格式不正确，支持 yyyy-MM-dd、yyyy/M/d、yy/M/d 等年/月/日格式");
    }
}
