package com.liangyu.system.utils;

import java.util.Map;

import com.liangyu.common.utils.StringUtils;

/**
 * 中核质量计划变更单列表排序字段白名单。
 */
public final class SfCnncQualityPlanChangeOrderBy
{
    private static final Map<String, String> ORDER_COLUMNS = Map.ofEntries(
            Map.entry("changeNo", "c.change_no"),
            Map.entry("qualityPlanName", "c.quality_plan_name"),
            Map.entry("qualityPlanNo", "c.quality_plan_no"),
            Map.entry("version", "c.version"),
            Map.entry("status", "c.status"),
            Map.entry("updateTime", "c.update_time"));

    private SfCnncQualityPlanChangeOrderBy()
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
