package com.liangyu.system.enums;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import java.util.Arrays;
import java.util.List;

/** RCA 报告业务状态编码。 */
public enum SfRcaStatus
{
    DRAFT(0, "草稿", "default"),
    PROCESSING(1, "处理中", "processing"),
    CLOSED(2, "已关闭", "success"),
    TERMINATED(3, "已终止", "error");

    private final int code;
    private final String label;
    private final String color;

    SfRcaStatus(int code, String label, String color)
    {
        this.code = code;
        this.label = label;
        this.color = color;
    }

    public int getCode() { return code; }
    public String getLabel() { return label; }

    /** 返回列表筛选和回显使用的状态元数据。 */
    public static JSONArray options()
    {
        JSONArray options = new JSONArray();
        int order = 0;
        for (SfRcaStatus value : values())
        {
            JSONObject option = new JSONObject();
            option.put("label", value.label);
            option.put("value", value.code);
            option.put("color", value.color);
            option.put("default", value == DRAFT);
            option.put("order", order++);
            options.add(option);
        }
        return options;
    }

    /** 按稳定数值编码解析，非法编码立即阻断写入或筛选。 */
    public static SfRcaStatus fromCode(int code)
    {
        return Arrays.stream(values()).filter(value -> value.code == code).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("未知 意见整改单 状态编码: " + code));
    }

    /** 返回包含关键词的状态编码，用于全局搜索。 */
    public static List<Integer> matchingCodes(String keyword)
    {
        String value = keyword == null ? "" : keyword.trim();
        return Arrays.stream(values()).filter(item -> item.label.contains(value) && !value.isEmpty())
                .map(SfRcaStatus::getCode).toList();
    }
}
