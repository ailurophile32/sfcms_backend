package com.liangyu.system.enums;

import java.util.Arrays;

/** 监造协议候选见证点实际匹配到的计划来源，仅用于候选计算和来源追溯。 */
public enum SfAgreementMatchedPlanSourceType
{
    DISPATCH_PLAN(0, "dispatch", "生产调度计划"),
    COMPONENT_PLAN(1, "component", "部套件计划");

    private final int code;

    private final String key;

    private final String label;

    SfAgreementMatchedPlanSourceType(int code, String key, String label)
    {
        this.code = code;
        this.key = key;
        this.label = label;
    }

    public int getCode()
    {
        return code;
    }

    public String getKey()
    {
        return key;
    }

    public String getLabel()
    {
        return label;
    }

    /** 按候选查询返回的稳定编码解析计划来源。 */
    public static SfAgreementMatchedPlanSourceType fromCode(Integer code)
    {
        if (code == null)
        {
            return null;
        }
        return Arrays.stream(values()).filter(item -> item.code == code).findFirst().orElse(null);
    }
}
