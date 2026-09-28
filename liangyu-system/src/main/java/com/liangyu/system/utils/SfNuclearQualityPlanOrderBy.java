package com.liangyu.system.utils;

import java.util.Map;

import com.liangyu.common.utils.StringUtils;

/**
 * 核电质量计划列表排序字段白名单。
 */
public final class SfNuclearQualityPlanOrderBy
{
    private static final Map<String, String> ORDER_COLUMNS = Map.ofEntries(
            Map.entry("template", "template_type"),
            Map.entry("templateType", "template_type"),
            Map.entry("productType", "p.product_type"),
            Map.entry("projectName", "p.project_name"),
            Map.entry("planTitle", "p.plan_title"),
            Map.entry("planNo", "p.plan_no"),
            Map.entry("subject", "p.subject"),
            Map.entry("revision", "p.revision"),
            Map.entry("status", "display_status"),
            Map.entry("hasChange", "has_change_sort"),
            Map.entry("relatedChangeNo", "latest_change_id"),
            Map.entry("updateTime", "p.update_time"));

    private SfNuclearQualityPlanOrderBy()
    {
    }

    /**
     * 根据前端通用表格排序字段生成安全的 SQL order by 片段。
     */
    public static String resolveListOrderBy(String orderByColumn, String isAsc)
    {
        if (StringUtils.isEmpty(orderByColumn))
        {
            return "";
        }
        String column = ORDER_COLUMNS.get(orderByColumn);
        if (StringUtils.isEmpty(column))
        {
            return "";
        }
        return column + " " + normalizeDirection(isAsc);
    }

    private static String normalizeDirection(String isAsc)
    {
        if ("descending".equals(isAsc) || "desc".equalsIgnoreCase(isAsc))
        {
            return "desc";
        }
        return "asc";
    }
}
