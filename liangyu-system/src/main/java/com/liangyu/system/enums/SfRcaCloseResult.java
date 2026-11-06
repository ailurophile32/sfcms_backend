package com.liangyu.system.enums;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import java.util.Arrays;

/** RCA 关闭验证结果编码。 */
public enum SfRcaCloseResult
{
    QUALIFIED(0, "合格", "success"), UNQUALIFIED(1, "不合格", "error"), NOT_APPLICABLE(2, "不适用", "default");
    private final int code; private final String label; private final String color;
    SfRcaCloseResult(int code, String label, String color) { this.code = code; this.label = label; this.color = color; }
    public int getCode() { return code; }
    public String getLabel() { return label; }
    /** 非法编码直接阻断关闭验证写入。 */
    public static SfRcaCloseResult fromCode(int code) { return Arrays.stream(values()).filter(v -> v.code == code).findFirst().orElseThrow(() -> new IllegalArgumentException("未知 意见整改单 关闭验证结果编码: " + code)); }
    /** 返回前端统一选项元数据。 */
    public static JSONArray options() { JSONArray rows = new JSONArray(); int order = 0; for (SfRcaCloseResult value : values()) { JSONObject row = new JSONObject(); row.put("label", value.label); row.put("value", value.code); row.put("color", value.color); row.put("default", value == QUALIFIED); row.put("order", order++); rows.add(row); } return rows; }
}
