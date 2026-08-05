package com.liangyu.system.enums;

import java.util.Arrays;
import java.util.List;

/** 生产调度 Excel 导入日志状态。 */
public enum SfDispatchImportStatus
{
    SUCCESS("0", "成功", "success"),
    PARTIAL("1", "部分成功", "warning"),
    FAILED("2", "失败", "danger");

    private final String code;

    private final String label;

    private final String listClass;

    SfDispatchImportStatus(String code, String label, String listClass)
    {
        this.code = code;
        this.label = label;
        this.listClass = listClass;
    }

    public String getCode()
    {
        return code;
    }

    public String getLabel()
    {
        return label;
    }

    public String getListClass()
    {
        return listClass;
    }

    public static SfDispatchImportStatus fromCode(String code)
    {
        if (code == null)
        {
            return null;
        }
        return Arrays.stream(values()).filter(item -> item.code.equals(code)).findFirst().orElse(null);
    }

    public static String labelOf(String code)
    {
        SfDispatchImportStatus status = fromCode(code);
        return status == null ? code : status.label;
    }

    public static List<Option> options()
    {
        return Arrays.stream(values()).map(item -> new Option(item.label, item.code, item.listClass)).toList();
    }

    public record Option(String label, String value, String listClass)
    {
    }
}
