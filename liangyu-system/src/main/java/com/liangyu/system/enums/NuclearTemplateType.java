package com.liangyu.system.enums;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;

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

    /** 返回前端筛选和回显使用的模板类型选项。 */
    public static JSONArray options()
    {
        JSONArray rows = new JSONArray();
        for (NuclearTemplateType type : values())
        {
            JSONObject row = new JSONObject();
            row.put("label", type.label);
            row.put("value", type.code);
            rows.add(row);
        }
        return rows;
    }
}
