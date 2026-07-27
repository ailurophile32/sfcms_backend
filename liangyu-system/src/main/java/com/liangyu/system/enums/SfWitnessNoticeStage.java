package com.liangyu.system.enums;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;

public enum SfWitnessNoticeStage
{
    NOTICE_ENTRY(0, "通知录入", 20),
    CUSTOMER_ATTEND(1, "客户出席", 40),
    INTERNAL_ATTEND(2, "内部出席", 60),
    EXECUTION(3, "见证执行", 80),
    CLOSE(4, "审核关闭", 100);

    private final int code;
    private final String label;
    private final int progress;

    SfWitnessNoticeStage(int code, String label, int progress)
    {
        this.code = code;
        this.label = label;
        this.progress = progress;
    }

    public int getCode()
    {
        return code;
    }

    public String getLabel()
    {
        return label;
    }

    public int getProgress()
    {
        return progress;
    }

    public static SfWitnessNoticeStage fromCode(Integer code)
    {
        if (code != null)
        {
            for (SfWitnessNoticeStage value : values())
            {
                if (value.code == code)
                {
                    return value;
                }
            }
        }
        return NOTICE_ENTRY;
    }

    public static JSONArray options()
    {
        JSONArray rows = new JSONArray();
        for (SfWitnessNoticeStage value : values())
        {
            JSONObject row = new JSONObject();
            row.put("label", value.label);
            row.put("value", value.code);
            row.put("progress", value.progress);
            rows.add(row);
        }
        return rows;
    }
}
