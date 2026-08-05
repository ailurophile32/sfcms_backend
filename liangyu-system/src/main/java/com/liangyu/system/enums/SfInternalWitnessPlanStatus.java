package com.liangyu.system.enums;

import java.util.Arrays;
import java.util.List;

/** 厂内见证计划下达和确认状态。 */
public enum SfInternalWitnessPlanStatus
{
    TO_ISSUE(0, "待下达"),
    ISSUED_CONFIRMING(1, "已下达待确认"),
    NOTICE_READY(2, "待发通知单"),
    WAIT_EXECUTION(3, "待执行"),
    COMPLETED(4, "已完成"),
    WITHDRAWN(5, "已撤回");

    private final int code;

    private final String label;

    SfInternalWitnessPlanStatus(int code, String label)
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

    /** 按数据库编码解析计划状态。 */
    public static SfInternalWitnessPlanStatus fromCode(Integer code)
    {
        if (code == null)
        {
            return null;
        }
        return Arrays.stream(values()).filter(item -> item.code == code).findFirst().orElse(null);
    }

    /** 返回前端状态标签选项。 */
    public static List<Option> options()
    {
        return Arrays.stream(values()).map(item -> new Option(item.label, item.code)).toList();
    }

    public static List<Integer> matchingCodes(String keyword)
    {
        String text = keyword == null ? "" : keyword.trim();
        if (text.isEmpty())
        {
            return List.of();
        }
        return Arrays.stream(values()).filter(item -> item.label.contains(text))
                .map(SfInternalWitnessPlanStatus::getCode).toList();
    }

    /** 前端状态选项。 */
    public record Option(String label, int value)
    {
    }
}
