package com.liangyu.system.enums;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Business yes/no flags are stored as numeric 0/1.
 */
public enum BusinessYesNo
{
    NO(0, "否"),
    YES(1, "是");

    private final Integer code;
    private final String label;

    BusinessYesNo(Integer code, String label)
    {
        this.code = code;
        this.label = label;
    }

    public Integer getCode()
    {
        return code;
    }

    public String getLabel()
    {
        return label;
    }

    /**
     * 构造前端选择和展示使用的是/否选项。
     *
     * @return 按否、是顺序排列的数值选项
     */
    public static List<Option> options()
    {
        return Arrays.stream(values()).map(item -> new Option(item.label, item.code)).toList();
    }

    /** 前端是/否选项。 */
    public record Option(String label, int value)
    {
    }

    /**
     * Accepts 0/1, 是/否 and legacy Y/N input.
     */
    public static Integer parseCode(Object value)
    {
        if (value == null)
        {
            return null;
        }
        if (value instanceof Number number)
        {
            int code = number.intValue();
            return code == YES.code ? YES.code : code == NO.code ? NO.code : null;
        }
        String text = String.valueOf(value).trim();
        if (text.isEmpty())
        {
            return null;
        }
        String upper = text.toUpperCase(Locale.ROOT);
        if ("1".equals(upper) || "Y".equals(upper) || "是".equals(text))
        {
            return YES.code;
        }
        if ("0".equals(upper) || "N".equals(upper) || "否".equals(text))
        {
            return NO.code;
        }
        return null;
    }

    public static Integer defaultNo(Object value)
    {
        Integer code = parseCode(value);
        return code == null ? NO.code : code;
    }
}
