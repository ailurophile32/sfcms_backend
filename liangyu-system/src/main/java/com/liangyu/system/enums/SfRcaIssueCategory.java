package com.liangyu.system.enums;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import java.util.Arrays;

/** RCA 问题归类编码。 */
public enum SfRcaIssueCategory
{
    QUALITY(0, "质量"), TECHNICAL(1, "技术"), MANAGEMENT(2, "管理"), OTHER(3, "其他");
    private final int code;
    private final String label;
    SfRcaIssueCategory(int code, String label) { this.code = code; this.label = label; }
    public int getCode() { return code; }
    public String getLabel() { return label; }
    /** 非法编码直接阻断问题归类写入。 */
    public static SfRcaIssueCategory fromCode(int code) { return Arrays.stream(values()).filter(v -> v.code == code).findFirst().orElseThrow(() -> new IllegalArgumentException("未知 意见整改单 问题归类编码: " + code)); }
    /** 返回前端统一选项元数据。 */
    public static JSONArray options() { return options(values()); }
    private static JSONArray options(SfRcaIssueCategory[] values) { JSONArray rows = new JSONArray(); int order = 0; for (SfRcaIssueCategory value : values) { JSONObject row = new JSONObject(); row.put("label", value.label); row.put("value", value.code); row.put("default", value == QUALITY); row.put("order", order++); rows.add(row); } return rows; }
}
