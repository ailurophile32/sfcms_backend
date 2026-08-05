package com.liangyu.system.enums;

import java.util.Arrays;
import java.util.List;

/** 生产调度 Excel 导入日志状态。 */
public enum SfDispatchImportStatus
{
    SUCCESS("0", "成功"),
    PARTIAL("1", "部分成功"),
    FAILED("2", "失败");

    private final String code;

    private final String label;

    SfDispatchImportStatus(String code, String label)
    {
        this.code = code;
        this.label = label;
    }

    public String getCode()
    {
        return code;
    }

    public String getLabel()
    {
        return label;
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
        return Arrays.stream(values()).map(item -> new Option(item.label, item.code)).toList();
    }

    public record Option(String label, String value)
    {
    }
}
