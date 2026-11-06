package com.liangyu.system.enums;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import java.util.Arrays;

/** RCA 问题等级编码。 */
public enum SfRcaIssueLevel
{
    GENERAL(0, "一般", "default"), IMPORTANT(1, "重要", "warning");
    private final int code; private final String label; private final String color;
    SfRcaIssueLevel(int code, String label, String color) { this.code = code; this.label = label; this.color = color; }
    public int getCode() { return code; } public String getLabel() { return label; }
    /** 非法编码直接阻断问题等级写入。 */
    public static SfRcaIssueLevel fromCode(int code) { return Arrays.stream(values()).filter(v -> v.code == code).findFirst().orElseThrow(() -> new IllegalArgumentException("未知 意见整改单 问题等级编码: " + code)); }
    /** 返回前端统一选项元数据。 */
    public static JSONArray options() { JSONArray rows = new JSONArray(); int order = 0; for (SfRcaIssueLevel value : values()) { JSONObject row = new JSONObject(); row.put("label", value.label); row.put("value", value.code); row.put("color", value.color); row.put("default", value == GENERAL); row.put("order", order++); rows.add(row); } return rows; }
}
