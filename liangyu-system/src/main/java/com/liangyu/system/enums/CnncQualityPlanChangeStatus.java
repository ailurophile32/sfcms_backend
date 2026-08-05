package com.liangyu.system.enums;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import java.util.Arrays;
import java.util.List;

/** 中核质量计划变更单状态编码。 */
public enum CnncQualityPlanChangeStatus
{
    /** 草稿，编码 0。 */
    DRAFT(0, "草稿"),
    /** 待审核，编码 1。 */
    WAIT_REVIEW(1, "待审核"),
    /** 待批准，编码 2。 */
    WAIT_APPROVAL(2, "待批准"),
    /** 待监造确认，编码 3。 */
    WAIT_SUPERVISION(3, "待监造确认"),
    /** 已完成，编码 4。 */
    APPROVED(4, "已完成"),
    /** 已关闭，编码 5。 */
    CLOSED(5, "已关闭"),
    /** 异常终止，编码 6。 */
    TERMINATED(6, "异常终止");

    private final int code;
    private final String label;

    CnncQualityPlanChangeStatus(int code, String label)
    {
        this.code = code;
        this.label = label;
    }

    /** 返回数据库使用的状态编码。 */
    public int getCode()
    {
        return code;
    }

    /** 返回状态展示文案。 */
    public String getLabel()
    {
        return label;
    }

    /** 按数据库编码解析变更单状态。 */
    public static CnncQualityPlanChangeStatus fromCode(int code)
    {
        for (CnncQualityPlanChangeStatus status : values())
        {
            if (status.code == code) return status;
        }
        throw new IllegalArgumentException("未知中核质量计划变更单状态编码: " + code);
    }

    /** 返回前端筛选和回显使用的状态选项。 */
    public static JSONArray options()
    {
        JSONArray rows = new JSONArray();
        for (CnncQualityPlanChangeStatus status : values())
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
        return codes(APPROVED, CLOSED, TERMINATED);
    }

    /** 返回前端删除按钮预判可尝试删除的业务状态编码，后端仍做最终校验。 */
    public static JSONArray deleteCandidateStatuses()
    {
        return codes(DRAFT, APPROVED, TERMINATED);
    }

    public static List<Integer> matchingCodes(String keyword)
    {
        String text = keyword == null ? "" : keyword.trim();
        if (text.isEmpty())
        {
            return List.of();
        }
        return Arrays.stream(values()).filter(item -> item.label.contains(text))
                .map(CnncQualityPlanChangeStatus::getCode).toList();
    }

    private static JSONArray codes(CnncQualityPlanChangeStatus... statuses)
    {
        JSONArray rows = new JSONArray();
        for (CnncQualityPlanChangeStatus status : statuses)
        {
            rows.add(status.code);
        }
        return rows;
    }
}
