package com.liangyu.system.enums;

import java.util.Arrays;
import java.util.List;

/** 厂内见证计划可手工维护的见证类型。 */
public enum SfInternalWitnessPointType
{
    W("W", "W"),
    H("H", "H"),
    R("R", "R");

    private final String value;

    private final String label;

    SfInternalWitnessPointType(String value, String label)
    {
        this.value = value;
        this.label = label;
    }

    public String getValue()
    {
        return value;
    }

    public String getLabel()
    {
        return label;
    }

    /** 判断是否为页面允许手工选择的新值。 */
    public static boolean isEditableValue(String value)
    {
        return Arrays.stream(values()).anyMatch(item -> item.value.equals(value));
    }

    /** 返回页面见证类型下拉选项。 */
    public static List<Option> options()
    {
        return Arrays.stream(values()).map(item -> new Option(item.label, item.value)).toList();
    }

    /** 前端 Select 选项。 */
    public record Option(String label, String value)
    {
    }
}
