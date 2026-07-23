package com.liangyu.system.enums;

import java.util.Arrays;
import java.util.List;

/** 厂内见证执行结果。 */
public enum SfInternalWitnessResult
{
    NOT_WITNESSED(0, "未见证"),
    FIRST_PASS(1, "一次通过"),
    NON_FIRST_PASS(2, "非一次通过"),
    RECTIFYING(3, "不通过整改中"),
    SKIPPED(4, "越点");

    private final int code;

    private final String label;

    SfInternalWitnessResult(int code, String label)
    {
        this.code = code;
        this.label = label;
    }

    public int getCode()
    {
        return code;
    }

    public String getLabel()
    {
        return label;
    }

    /** 按数据库编码解析见证结果。 */
    public static SfInternalWitnessResult fromCode(Integer code)
    {
        if (code == null)
        {
            return null;
        }
        return Arrays.stream(values()).filter(item -> item.code == code).findFirst().orElse(null);
    }

    /** 返回前端见证结果选项。 */
    public static List<Option> options()
    {
        return Arrays.stream(values()).map(item -> new Option(item.label, item.code)).toList();
    }

    /** 前端 Select 选项。 */
    public record Option(String label, int value)
    {
    }
}
