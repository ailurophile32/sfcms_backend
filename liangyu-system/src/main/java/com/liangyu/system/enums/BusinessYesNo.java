package com.liangyu.system.enums;

import java.util.Arrays;
import java.util.List;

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
        if ("1".equals(text) || "是".equals(text))
        {
            return YES.code;
        }
        if ("0".equals(text) || "否".equals(text))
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
