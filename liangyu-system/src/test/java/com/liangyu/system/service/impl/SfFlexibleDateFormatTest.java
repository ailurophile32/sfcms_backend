package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.Date;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import com.liangyu.common.config.serializer.FlexibleDateDeserializer;
import com.liangyu.common.utils.DateUtils;

/**
 * 验证通用日期工具类及反序列化器对日常日期格式的增强解析与安全拦截能力。
 *
 * 功能职责：覆盖 26/5/31、2026年/5月/31日、20260531 等格式解析，并严格拦截 26/2/29 等非法日期。
 */
class SfFlexibleDateFormatTest
{
    @ParameterizedTest
    @ValueSource(strings = {
        "26/5/31",
        "26-5-31",
        "26.5.31",
        "2026年/5月/31日",
        "26年/5月/31日",
        "2026年-5月-31日",
        "2026年5月31日",
        "2026年05月31日",
        "20260531",
        "2026-5-31",
        "2026/5/31",
        "2026.5.31",
        "2026-05-31",
        "2026/05/31",
        "2026.05.31"
    })
    void shouldParseDailyDateFormatsSuccessfully(String input)
    {
        Date dateFromUtils = DateUtils.parseDate(input);
        assertNotNull(dateFromUtils, "DateUtils 必须能成功解析日常格式: " + input);
        assertEquals("2026-05-31", DateUtils.dateTime(dateFromUtils), "DateUtils 解析出的日期字符串不符合预期");

        Date dateFromDeserializer = FlexibleDateDeserializer.parse(input, ZoneId.systemDefault());
        assertNotNull(dateFromDeserializer, "FlexibleDateDeserializer 必须能成功解析日常格式: " + input);
        assertEquals("2026-05-31", DateUtils.dateTime(dateFromDeserializer), "FlexibleDateDeserializer 解析出的日期字符串不符合预期");
    }

    @Test
    void shouldParseDateTimeWithFlexibleFormats()
    {
        Date dt1 = DateUtils.parseDate("26/5/31 14:30:00");
        assertNotNull(dt1);
        assertEquals("2026-05-31 14:30:00", DateUtils.parseDateToStr("yyyy-MM-dd HH:mm:ss", dt1));

        Date dt2 = DateUtils.parseDate("2026年/5月/31日 14:30:00");
        assertNotNull(dt2);
        assertEquals("2026-05-31 14:30:00", DateUtils.parseDateToStr("yyyy-MM-dd HH:mm:ss", dt2));

        Date dt3 = DateUtils.parseDate("2026-05-31T14:30:00");
        assertNotNull(dt3);
        assertEquals("2026-05-31 14:30:00", DateUtils.parseDateToStr("yyyy-MM-dd HH:mm:ss", dt3));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "26/2/29",       // 2026 年平年无 2月29日
        "2026-02-29",    // 2026 年平年无 2月29日
        "2026-02-30",    // 2月无 30日
        "26/4/31",       // 4月小月仅30天
        "2026-13-01",    // 无效月份 13
        "2026-00-01",    // 无效月份 0
        "20260229",      // 平年 2月29日
        "invalid-date"
    })
    void shouldRejectInvalidCalendarDates(String invalidInput)
    {
        Date dateFromUtils = DateUtils.parseDate(invalidInput);
        assertNull(dateFromUtils, "DateUtils 必须安全拦截非法日历日期: " + invalidInput);

        assertThrows(DateTimeException.class, () ->
            FlexibleDateDeserializer.parse(invalidInput, ZoneId.systemDefault()),
            "FlexibleDateDeserializer 必须抛出异常拦截非法日历日期: " + invalidInput
        );
    }

    @Test
    void shouldAcceptLeapYearFeb29()
    {
        // 2024 年是闰年
        Date date = DateUtils.parseDate("24/2/29");
        assertNotNull(date);
        assertEquals("2024-02-29", DateUtils.dateTime(date));

        Date date2 = FlexibleDateDeserializer.parse("24/2/29", ZoneId.systemDefault());
        assertNotNull(date2);
        assertEquals("2024-02-29", DateUtils.dateTime(date2));
    }
}
