package com.liangyu.system.utils;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import java.util.Locale;
import java.util.Set;

/** 正文版次是唯一业务来源；旧冗余字段仅用于正文对应字段不存在的兼容读取。 */
public final class NuclearQualityPlanRevision
{
    private static final Set<String> HEADERS = Set.of("版本", "rev", "版本rev", "日期", "date", "日期date");

    private NuclearQualityPlanRevision() { }

    public static String valid(Object value)
    {
        if (!(value instanceof String text)) return "";
        text = text.strip();
        return HEADERS.contains(text.replaceAll("\\s", "").toLowerCase(Locale.ROOT)) ? "" : text;
    }

    public static String resolve(Integer templateType, String formJson, String legacy)
    {
        JSONObject form;
        try { form = JSON.parseObject(formJson); }
        catch (RuntimeException error) { form = null; }
        if (form == null) return valid(legacy);
        JSONObject data = form.get("data") instanceof JSONObject object ? object : new JSONObject();
        if (Integer.valueOf(0).equals(templateType))
        {
            // 显式空值仍是正文事实，不能复活旧字段。
            if (data.containsKey("coverRev")) return valid(data.get("coverRev"));
            String previous = valid(data.get("qualityPlanRev"));
            return previous.isEmpty() ? valid(legacy) : previous;
        }
        if (form.containsKey("revisionRows"))
        {
            if (form.get("revisionRows") instanceof JSONArray rows)
                for (int i = rows.size() - 1; i >= 0; i--)
                    if (rows.get(i) instanceof JSONObject row)
                    {
                        String revision = valid(row.get("rev"));
                        if (!revision.isEmpty()) return revision;
                    }
            return "";
        }
        if (data.containsKey("rev")) return valid(data.get("rev"));
        return valid(legacy);
    }

    public static String resolve(SfNuclearQualityPlan plan)
    {
        return resolve(plan.getTemplateType(), plan.getFormJson(), plan.getRevision());
    }

    public static SfNuclearQualityPlan apply(SfNuclearQualityPlan plan)
    {
        if (plan != null) plan.setRevision(resolve(plan));
        return plan;
    }
}
