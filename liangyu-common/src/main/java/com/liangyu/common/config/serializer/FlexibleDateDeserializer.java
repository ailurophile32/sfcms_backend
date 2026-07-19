package com.liangyu.common.config.serializer;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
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
    private static final Pattern DATE_ONLY_PATTERN =
        Pattern.compile("^(\\d{2}|\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})$");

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
        String normalized = text.replace('年', '-').replace('月', '-').replace("日", "");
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

        LocalDateTime dateTime = LocalDateTime.parse(text, LEGACY_DATE_TIME_FORMATTER);
        return Date.from(dateTime.atZone(effectiveZoneId).toInstant());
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
