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

    public static JSONArray options()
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
