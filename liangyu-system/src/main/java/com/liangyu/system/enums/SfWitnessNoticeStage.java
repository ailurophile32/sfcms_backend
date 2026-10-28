package com.liangyu.system.enums;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;

/** 见证通知五个办理节点与独立完成节点的阶段编码和进度。 */
public enum SfWitnessNoticeStage
{
    NOTICE_ENTRY(0, "见证通知信息录入", 0),
    CUSTOMER_ATTEND(1, "客户出席人员安排", 20),
    INTERNAL_ATTEND(2, "内部出席人员安排", 40),
    EXECUTION(3, "见证执行信息录入", 60),
    CLOSE(4, "审核关闭", 80),
    COMPLETED(5, "完成", 100);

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

    /** 按业务编码解析阶段；空值或未知编码返回 null，避免被误认为通知录入。 */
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
        return null;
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
