package com.liangyu.system.enums;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;

public enum SfWitnessNoticeStatus
{
    DRAFT(0, "草稿"),
    PROCESSING(1, "处理中"),
    CLOSED(2, "已关闭"),
    TERMINATED(3, "已终止"),
    UNQUALIFIED(4, "不合格结束");

    private final int code;
    private final String label;

    SfWitnessNoticeStatus(int code, String label)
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

    public static SfWitnessNoticeStatus fromCode(Integer code)
    {
        if (code != null)
        {
            for (SfWitnessNoticeStatus value : values())
            {
                if (value.code == code)
                {
                    return value;
                }
            }
        }
        return DRAFT;
    }

    public static JSONArray options()
    {
        JSONArray rows = new JSONArray();
        for (SfWitnessNoticeStatus value : values())
        {
            JSONObject row = new JSONObject();
            row.put("label", value.label);
            row.put("value", value.code);
            rows.add(row);
        }
        return rows;
    }

    /** 返回流程展示中按业务状态视为终态的编码。 */
    public static JSONArray terminalStatuses()
    {
        JSONArray rows = new JSONArray();
        rows.add(CLOSED.code);
        rows.add(TERMINATED.code);
        rows.add(UNQUALIFIED.code);
        return rows;
    }
}
