package com.liangyu.system.enums;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import java.util.Arrays;
import java.util.List;

/** 核电质量计划办理状态，只用于展示和查询，不替换业务表的持久化状态编码。 */
public enum NuclearQualityPlanDisplayStatus
{
    DRAFT(0, "草稿"),
    REDISTRIBUTION(1, "待重新分发"),
    PREPARATION(2, "待工艺编制"),
    REVIEW(3, "待工艺审核"),
    APPROVAL(4, "待工艺审批"),
    COUNTERSIGN(5, "待质控会签"),
    COMPLETED(6, "已完成"),
    TERMINATED(7, "异常终止"),
    CLOSED(8, "已关闭"),
    MANUALLY_COMPLETED(9, "手动完成");

    private final int code;
    private final String label;

    NuclearQualityPlanDisplayStatus(int code, String label)
    {
        this.code = code;
        this.label = label;
    }

    public String getLabel()
    {
        return label;
    }

    public static NuclearQualityPlanDisplayStatus fromCode(int code)
    {
        return Arrays.stream(values()).filter(item -> item.code == code).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("未知质量计划办理状态编码: " + code));
    }

    public static JSONArray options()
    {
        JSONArray rows = new JSONArray();
        for (NuclearQualityPlanDisplayStatus status : values())
        {
            JSONObject row = new JSONObject();
            row.put("value", status.code);
            row.put("label", status.label);
            rows.add(row);
        }
        return rows;
    }

    public static List<Integer> matchingCodes(String keyword)
    {
        String text = keyword == null ? "" : keyword.trim();
        return text.isEmpty() ? List.of() : Arrays.stream(values())
                .filter(item -> item.label.contains(text)).map(item -> item.code).toList();
    }
}
