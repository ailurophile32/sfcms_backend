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
            Map.entry("currentNodeName", "i.current_node_name"),
            Map.entry("currentAssigneeName", "i.current_assignee_name"),
            Map.entry("stage", "p.stage"),
            Map.entry("createBy", "p.create_by"),
            Map.entry("createTime", "p.create_time"),
            Map.entry("remark", "p.remark"),
            Map.entry("updateBy", "p.update_by"),
            Map.entry("updateTime", "p.update_time"));

    private static final Map<String, String> VERSION_COLUMNS = Map.ofEntries(
            Map.entry("revision", "revision"),
            Map.entry("planTitle", "plan_title"),
            Map.entry("createBy", "create_by"),
            Map.entry("createTime", "create_time"));

    private static final Map<String, String> EDIT_RECORD_COLUMNS = Map.ofEntries(
            Map.entry("createTime", "create_time"),
            Map.entry("nodeName", "node_name"),
            Map.entry("operatorUserName", "operator_user_name"));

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

    public static String resolveVersionOrderBy(String orderByColumn, String isAsc)
    {
        return resolve(VERSION_COLUMNS, orderByColumn, isAsc, "plan_id desc NULLS LAST");
    }

    public static String resolveEditRecordOrderBy(String orderByColumn, String isAsc)
    {
        return resolve(EDIT_RECORD_COLUMNS, orderByColumn, isAsc, "record_id desc NULLS LAST");
    }

    private static String resolve(Map<String, String> columns, String orderByColumn, String isAsc, String fallback)
    {
        String column = orderByColumn == null ? null : columns.get(orderByColumn);
        return column == null ? fallback : column + " " + normalizeDirection(isAsc);
    }

    private static String normalizeDirection(String isAsc)
    {
        if ("descending".equals(isAsc) || "desc".equalsIgnoreCase(isAsc))
        {
            return "desc NULLS LAST";
        }
        return "asc NULLS FIRST";
    }
}
