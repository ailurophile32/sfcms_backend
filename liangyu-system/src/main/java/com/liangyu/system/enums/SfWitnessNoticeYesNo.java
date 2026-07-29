package com.liangyu.system.enums;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;

public enum SfWitnessNoticeYesNo
{
    NO(0, "否"),
    YES(1, "是");

    private final int code;
    private final String label;

    SfWitnessNoticeYesNo(int code, String label)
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

    public static String label(Integer code)
    {
        if (code != null)
        {
            for (SfWitnessNoticeYesNo value : values())
            {
                if (value.code == code)
                {
                    return value.label;
                }
            }
        }
        return "";
    }

    /** 返回默认是否选项顺序，供普通是否字段复用。 */
    public static JSONArray options()
    {
        return options(values());
    }

    /** 按调用方指定顺序输出是否选项，避免局部字段调序影响共享是否字段。 */
    public static JSONArray options(SfWitnessNoticeYesNo... values)
    {
        JSONArray rows = new JSONArray();
        for (SfWitnessNoticeYesNo value : values())
        {
            JSONObject row = new JSONObject();
            row.put("label", value.label);
            row.put("value", value.code);
            rows.add(row);
        }
        return rows;
    }
}
