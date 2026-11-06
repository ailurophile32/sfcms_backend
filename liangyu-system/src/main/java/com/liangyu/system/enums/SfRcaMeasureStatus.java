package com.liangyu.system.enums;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import java.util.Arrays;

/** RCA 纠正措施执行状态编码。 */
public enum SfRcaMeasureStatus
{
    NOT_STARTED(0, "未开始", "default"), PROCESSING(1, "进行中", "processing"), COMPLETED(2, "已完成", "success");
    private final int code; private final String label; private final String color;
    SfRcaMeasureStatus(int code, String label, String color) { this.code = code; this.label = label; this.color = color; }
    public int getCode() { return code; }
    public String getLabel() { return label; }
    /** 非法编码直接阻断措施状态写入。 */
    public static SfRcaMeasureStatus fromCode(int code) { return Arrays.stream(values()).filter(v -> v.code == code).findFirst().orElseThrow(() -> new IllegalArgumentException("未知 意见整改单 措施状态编码: " + code)); }
    /** 返回前端统一选项元数据。 */
    public static JSONArray options() { JSONArray rows = new JSONArray(); int order = 0; for (SfRcaMeasureStatus value : values()) { JSONObject row = new JSONObject(); row.put("label", value.label); row.put("value", value.code); row.put("color", value.color); row.put("default", value == NOT_STARTED); row.put("order", order++); rows.add(row); } return rows; }
}
