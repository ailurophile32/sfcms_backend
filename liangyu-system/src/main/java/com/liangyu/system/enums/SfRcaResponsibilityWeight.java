package com.liangyu.system.enums;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import java.util.Arrays;

/** RCA 责任权重编码。 */
public enum SfRcaResponsibilityWeight
{
    PRIMARY(0, "主责"), SECONDARY(1, "次责");
    private final int code; private final String label;
    SfRcaResponsibilityWeight(int code, String label) { this.code = code; this.label = label; }
    public int getCode() { return code; }
    public String getLabel() { return label; }
    /** 非法编码直接阻断责任权重写入。 */
    public static SfRcaResponsibilityWeight fromCode(int code) { return Arrays.stream(values()).filter(v -> v.code == code).findFirst().orElseThrow(() -> new IllegalArgumentException("未知 RCA 责任权重编码: " + code)); }
    /** 返回前端统一选项元数据。 */
    public static JSONArray options() { JSONArray rows = new JSONArray(); int order = 0; for (SfRcaResponsibilityWeight value : values()) { JSONObject row = new JSONObject(); row.put("label", value.label); row.put("value", value.code); row.put("default", value == PRIMARY); row.put("order", order++); rows.add(row); } return rows; }
}
