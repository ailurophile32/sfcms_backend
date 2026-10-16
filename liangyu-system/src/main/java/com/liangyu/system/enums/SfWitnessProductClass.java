package com.liangyu.system.enums;

import java.util.Arrays;

/** 见证通知产品分类（sf_witness_notice.product_type）；统计看板按此区分常规与核电，库中只存编码。 */
public enum SfWitnessProductClass
{
    REGULAR(0, "常规"),
    NUCLEAR(1, "核电");

    /** 通知缺失或编码未识别时的展示文案；不归入任一分类，避免把缺口算成常规。 */
    public static final String UNCLASSIFIED_LABEL = "未分类";

    private final int code;

    private final String label;

    SfWitnessProductClass(int code, String label)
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

    /** 按数据库编码解析；未知编码返回 null 由调用方归入未分类。 */
    public static SfWitnessProductClass fromCode(Integer code)
    {
        if (code == null)
        {
            return null;
        }
        return Arrays.stream(values()).filter(item -> item.code == code).findFirst().orElse(null);
    }
}
