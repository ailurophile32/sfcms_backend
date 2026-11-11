package com.liangyu.system.enums;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import java.util.Arrays;

/** RCA 关闭验证结果编码。 */
public enum SfRcaCloseResult
{
    QUALIFIED(0, "通过", "success"), UNQUALIFIED(1, "不通过", "error"), NOT_APPLICABLE(2, "不适用", "default");
    private final int code; private final String label; private final String color;
    SfRcaCloseResult(int code, String label, String color) { this.code = code; this.label = label; this.color = color; }
    public int getCode() { return code; }
    public String getLabel() { return label; }
    /** 非法编码直接阻断关闭验证写入。 */
    public static SfRcaCloseResult fromCode(int code) { return Arrays.stream(values()).filter(v -> v.code == code).findFirst().orElseThrow(() -> new IllegalArgumentException("未知 意见整改单 关闭验证结果编码: " + code)); }
    /** 新选择仅开放通过和不通过，编码 2 继续保留用于历史解析。 */
    public static JSONArray options()
    {
        JSONArray rows = new JSONArray();
        rows.add(QUALIFIED.option());
        rows.add(UNQUALIFIED.option());
        return rows;
    }

    /** 历史不适用项仅用于已保存值的禁用回显，不能重新选择或用于关闭。 */
    public static JSONArray legacyOptions()
    {
        JSONArray rows = new JSONArray();
        rows.add(NOT_APPLICABLE.option().fluentPut("disabled", true));
        return rows;
    }

    private JSONObject option()
    {
        return new JSONObject().fluentPut("label", label).fluentPut("value", code)
                .fluentPut("color", color).fluentPut("default", this == QUALIFIED).fluentPut("order", code)
                .fluentPut("meta", new JSONObject().fluentPut("blocksClose", this != QUALIFIED));
    }
}
