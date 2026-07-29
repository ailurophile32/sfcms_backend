package com.liangyu.system.enums;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;

/** 见证通知出席节点的参与状态，编码写入节点 JSON，文案仅用于界面展示。 */
public enum SfWitnessNoticeParticipation
{
    WAIVE(0, "放弃"),
    PARTICIPATE(1, "参与");

    private final int code;
    private final String label;

    SfWitnessNoticeParticipation(int code, String label)
    {
        this.code = code;
        this.label = label;
    }

    /** 返回写入出席节点 JSON 的稳定编码。 */
    public int getCode()
    {
        return code;
    }

    /** 返回供前端选择控件使用的稳定编码与展示文案。 */
    public static JSONArray options()
    {
        JSONArray rows = new JSONArray();
        for (SfWitnessNoticeParticipation value : values())
        {
            JSONObject row = new JSONObject();
            row.put("label", value.label);
            row.put("value", value.code);
            rows.add(row);
        }
        return rows;
    }
}
