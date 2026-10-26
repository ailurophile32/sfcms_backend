package com.liangyu.system.enums;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import java.util.Arrays;
import java.util.List;

/** 质量监装放行业务状态编码。 */
public enum QualityMonitorReleaseStatus
{
    /** 草稿，编码 0。 */
    DRAFT(0, "草稿"),
    /** 质量放行流转中，编码 1。 */
    PROCESSING(1, "审批中"),
    /** 未开启监装的审批流程已关闭，编码 2。 */
    QUALITY_CLOSED(2, "审批关闭"),
    /** 监装放行流转中，编码 3。 */
    MONITOR_PROCESSING(3, "监装中"),
    /** 开启监装的审批流程已关闭，编码 4。 */
    MONITOR_CLOSED(4, "监装审批关闭"),
    /** 异常终止，编码 5。 */
    TERMINATED(5, "异常终止");

    private final int code;
    private final String label;

    QualityMonitorReleaseStatus(int code, String label)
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

    /** 按数据库编码解析状态。 */
    public static QualityMonitorReleaseStatus fromCode(int code)
    {
        for (QualityMonitorReleaseStatus status : values())
        {
            if (status.code == code)
            {
                return status;
            }
        }
        throw new IllegalArgumentException("未知质量监装放行状态编码: " + code);
    }

    /** 返回前端筛选和回显使用的状态选项。 */
    public static JSONArray options()
    {
        JSONArray rows = new JSONArray();
        for (QualityMonitorReleaseStatus status : values())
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
        return codes(QUALITY_CLOSED, MONITOR_CLOSED, TERMINATED);
    }

    /** 返回前端删除按钮预判可尝试删除的业务状态编码，后端仍做最终校验。 */
    public static JSONArray deleteCandidateStatuses()
    {
        return codes(DRAFT, QUALITY_CLOSED, MONITOR_CLOSED);
    }

    /** 返回包含关键词的状态编码，用于列表全局搜索。 */
    public static List<Integer> matchingCodes(String keyword)
    {
        String text = keyword == null ? "" : keyword.trim();
        if (text.isEmpty())
        {
            return List.of();
        }
        return Arrays.stream(values()).filter(item -> item.label.contains(text))
                .map(QualityMonitorReleaseStatus::getCode).toList();
    }

    private static JSONArray codes(QualityMonitorReleaseStatus... statuses)
    {
        JSONArray rows = new JSONArray();
        for (QualityMonitorReleaseStatus status : statuses)
        {
            rows.add(status.code);
        }
        return rows;
    }
}
