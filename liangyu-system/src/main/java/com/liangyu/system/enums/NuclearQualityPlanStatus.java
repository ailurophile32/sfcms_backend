package com.liangyu.system.enums;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import java.util.Arrays;
import java.util.List;

/** 核电质量计划状态编码。 */
public enum NuclearQualityPlanStatus
{
    /** 草稿，编码 0。 */
    DRAFT(0, "草稿"),
    /** 编制中，编码 1。 */
    PREPARING(1, "编制中"),
    /** 审批中，编码 2。 */
    APPROVING(2, "审批中"),
    /** 已完成，编码 3。 */
    COMPLETED(3, "已完成"),
    /** 已关闭，编码 4。 */
    CLOSED(4, "已关闭"),
    /** 异常终止，编码 5。 */
    TERMINATED(5, "异常终止");

    private final int code;
    private final String label;

    NuclearQualityPlanStatus(int code, String label)
    {
        this.code = code;
        this.label = label;
    }

    /** 返回数据库使用的计划状态编码。 */
    public int getCode()
    {
        return code;
    }

    /** 返回状态展示文案。 */
    public String getLabel()
    {
        return label;
    }

    /** 已关闭和异常终止同样属于流程终态，可用于判断升版资格。 */
    public boolean isTerminal()
    {
        return this == COMPLETED || this == CLOSED || this == TERMINATED;
    }

    /** 按数据库编码解析计划状态。 */
    public static NuclearQualityPlanStatus fromCode(int code)
    {
        for (NuclearQualityPlanStatus status : values())
        {
            if (status.code == code) return status;
        }
        throw new IllegalArgumentException("未知质量计划状态编码: " + code);
    }

    /** 返回前端筛选和回显使用的状态选项。 */
    public static JSONArray options()
    {
        JSONArray rows = new JSONArray();
        for (NuclearQualityPlanStatus status : values())
        {
            JSONObject row = new JSONObject();
            row.put("label", status.label);
            row.put("value", status.code);
            rows.add(row);
        }
        return rows;
    }

    /** 返回流程展示中按业务状态视为终态的编码。 */
    public static JSONArray terminalStatuses()
    {
        return codes(Arrays.stream(values()).filter(NuclearQualityPlanStatus::isTerminal)
                .toArray(NuclearQualityPlanStatus[]::new));
    }

    /** 返回前端删除按钮预判可尝试删除的业务状态编码，后端仍做最终校验。 */
    public static JSONArray deleteCandidateStatuses()
    {
        return codes(DRAFT, COMPLETED, TERMINATED);
    }

    public static List<Integer> matchingCodes(String keyword)
    {
        String text = keyword == null ? "" : keyword.trim();
        if (text.isEmpty())
        {
            return List.of();
        }
        return Arrays.stream(values()).filter(item -> item.label.contains(text)).map(NuclearQualityPlanStatus::getCode)
                .toList();
    }

    private static JSONArray codes(NuclearQualityPlanStatus... statuses)
    {
        JSONArray rows = new JSONArray();
        for (NuclearQualityPlanStatus status : statuses)
        {
            rows.add(status.code);
        }
        return rows;
    }
}
