package com.liangyu.system.enums;

import java.util.Arrays;
import java.util.List;

/** 厂内见证计划与见证点模板或来源计划的匹配状态。 */
public enum SfInternalWitnessMatchStatus
{
    UNMATCHED(0, "未匹配"),
    MATCHED(1, "已匹配"),
    MANUAL(2, "手工建点");

    private final int code;

    private final String label;

    SfInternalWitnessMatchStatus(int code, String label)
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

    /** 按数据库编码解析匹配状态。 */
    public static SfInternalWitnessMatchStatus fromCode(Integer code)
    {
        if (code == null)
        {
            return null;
        }
        return Arrays.stream(values()).filter(item -> item.code == code).findFirst().orElse(null);
    }

    /** 返回前端匹配状态选项。 */
    public static List<Option> options()
    {
        return Arrays.stream(values()).map(item -> new Option(item.label, item.code)).toList();
    }

    /** 前端 Select 选项。 */
    public record Option(String label, int value)
    {
    }
}
