package com.liangyu.system.enums;

import java.util.Arrays;
import java.util.List;

/** 厂内见证计划来源类型，数据库只保存稳定数值编码。 */
public enum SfInternalWitnessPlanSourceType
{
    NUCLEAR_PLAN(0, "核电计划"),
    DISPATCH_PLAN(1, "调度计划"),
    MANUAL(2, "手工建点"),
    SUPERVISION_AGREEMENT(3, "监造协议");

    private final int code;

    private final String label;

    SfInternalWitnessPlanSourceType(int code, String label)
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

    /** 按数据库编码解析来源类型。 */
    public static SfInternalWitnessPlanSourceType fromCode(Integer code)
    {
        if (code == null)
        {
            return null;
        }
        return Arrays.stream(values()).filter(item -> item.code == code).findFirst().orElse(null);
    }

    /** 返回前端状态栏所需的来源类型选项。 */
    public static List<Option> options()
    {
        return Arrays.stream(values()).map(item -> new Option(item.label, item.code)).toList();
    }

    /** 前端 Select 选项。 */
    public record Option(String label, int value)
    {
    }
}
