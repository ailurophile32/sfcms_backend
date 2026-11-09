package com.liangyu.system.enums;

import java.util.Arrays;
import java.util.List;

/** 供方见证计划状态；0/1 仅为历史兼容，新记录从待发通知单开始。 */
public enum SfSupplierWitnessPlanStatus
{
    TO_ISSUE(0, "待下达"),
    ISSUED_CONFIRMING(1, "已下达待确认"),
    NOTICE_READY(2, "待发通知单"),
    WAIT_EXECUTION(3, "待执行"),
    EXECUTING(4, "执行中"),
    EXECUTION_DONE(5, "执行完毕"),
    REISSUE_REQUIRED(6, "见证不合格请重发通知单");

    private final int code;
    private final String label;

    SfSupplierWitnessPlanStatus(int code, String label)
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

    /** 按数据库编码解析状态；未知编码返回 null，避免把异常数据误当成可编辑状态。 */
    public static SfSupplierWitnessPlanStatus fromCode(Integer code)
    {
        if (code == null)
        {
            return null;
        }
        return Arrays.stream(values()).filter(item -> item.code == code).findFirst().orElse(null);
    }

    public static List<Option> options()
    {
        return Arrays.stream(values()).map(item -> new Option(item.label, item.code)).toList();
    }

    public record Option(String label, int value)
    {
    }
}
