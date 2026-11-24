package com.liangyu.system.utils;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Collectors;

/** 供方来源使用文本序号和位置行键；只比较来源定义，不把文件、签字和附注纳入锁定。 */
public final class SupplierNuclearSourceProtection
{
    public static final String REASON = "该版本已被未删除的供方见证计划引用。工序序号、工序结构与内容、B/II 的 W/H 控制要求、产品及模板类型不能直接修改；如需调整请升版。其他字段可继续编辑。";

    private SupplierNuclearSourceProtection() { }

    public static List<String> changedFields(SfNuclearQualityPlan old, SfNuclearQualityPlan incoming)
    {
        List<String> changes = new ArrayList<>();
        if (!Objects.equals(old.getTemplateType(), incoming.getTemplateType())) changes.add("模板类型");
        if (!text(old.getProductType()).equals(text(incoming.getProductType()))) changes.add("产品类型");
        List<List<String>> before = definition(old.getFormJson(), old.getTemplateType());
        List<List<String>> after = definition(incoming.getFormJson(), incoming.getTemplateType());
        if (before.size() != after.size()) changes.add("工序增删");
        else if (!before.equals(after) && before.stream().collect(Collectors.groupingBy(row -> row, Collectors.counting()))
                .equals(after.stream().collect(Collectors.groupingBy(row -> row, Collectors.counting())))) changes.add("工序顺序");
        for (int column = 0; column < 3; column++)
        {
            final int index = column;
            if (!before.stream().map(row -> row.get(index)).toList().equals(after.stream().map(row -> row.get(index)).toList()))
                changes.add(List.of("工序序号", "工序内容", "B/II 的 W/H 控制要求").get(column));
        }
        return changes;
    }

    private static List<List<String>> definition(String formJson, Integer template)
    {
        JSONObject form = StringUtils.isBlank(formJson) ? new JSONObject() : JSON.parseObject(formJson);
        boolean cgn = Integer.valueOf(0).equals(template);
        JSONArray rows = form == null ? null : form.getJSONArray(cgn ? "processRows" : "qualityRows");
        List<List<String>> result = new ArrayList<>();
        for (int i = 0; rows != null && i < rows.size(); i++)
        {
            JSONObject row = rows.getJSONObject(i);
            if (row == null) row = new JSONObject();
            String points = text(row.getString(cgn ? "notificationPoint2" : "pointB")).toUpperCase(Locale.ROOT);
            result.add(List.of(text(row.getString("no")), text(row.getString(cgn ? "desc" : "procedure")),
                    (points.contains("W") ? "W" : "") + (points.contains("H") ? "H" : "")));
        }
        return result;
    }

    private static String text(String value) { return StringUtils.trimToEmpty(value); }
}
