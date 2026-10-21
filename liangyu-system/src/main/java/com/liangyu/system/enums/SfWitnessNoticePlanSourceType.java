package com.liangyu.system.enums;

import java.util.Arrays;

/** 见证通知候选计划来源；编码与通知分类语义保持一致。 */
public enum SfWitnessNoticePlanSourceType
{
    INTERNAL(0, "厂内"),
    SUPPLIER(1, "供方");

    private final int code;
    private final String label;

    SfWitnessNoticePlanSourceType(int code, String label)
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

    /** 按接口编码解析来源；未知编码返回 null 供调用方拒绝非法筛选。 */
    public static SfWitnessNoticePlanSourceType fromCode(Integer code)
    {
        if (code == null)
        {
            return null;
        }
        return Arrays.stream(values()).filter(item -> item.code == code).findFirst().orElse(null);
    }
}
