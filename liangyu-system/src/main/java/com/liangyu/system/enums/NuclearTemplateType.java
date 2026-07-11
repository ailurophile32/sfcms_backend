package com.liangyu.system.enums;

/** 核电质量计划模板类型编码。 */
public enum NuclearTemplateType
{
    /** 广核模板，编码 0。 */
    CGN(0, "广核"),
    /** 中核模板，编码 1。 */
    CNNC(1, "中核");

    private final int code;
    private final String label;

    NuclearTemplateType(int code, String label)
    {
        this.code = code;
        this.label = label;
    }

    /** 返回数据库使用的模板编码。 */
    public int getCode()
    {
        return code;
    }

    /** 返回模板展示名称。 */
    public String getLabel()
    {
        return label;
    }

    /** 按数据库编码解析模板类型。 */
    public static NuclearTemplateType fromCode(int code)
    {
        for (NuclearTemplateType type : values())
        {
            if (type.code == code) return type;
        }
        throw new IllegalArgumentException("未知模板类型编码: " + code);
    }
}
